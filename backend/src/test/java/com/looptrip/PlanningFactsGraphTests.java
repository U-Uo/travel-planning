package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class PlanningFactsGraphTests {

    @Test
    void fourFactNodesRunInParallelInsteadOfPayingTheSerialLatency() {
        ScriptedQueries queries = ScriptedQueries.available();
        queries.delayMillis = 500;
        ExecutorService tools = Executors.newFixedThreadPool(4);
        long started = System.nanoTime();
        try {
            PlanningResult result = engine(successGenerator(), queries, properties(Duration.ofSeconds(2)), tools)
                    .plan(request(2));
            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);

            assertThat(result.terminalState()).isEqualTo(TerminalState.SUCCESS);
            assertThat(elapsed).as("parallel elapsed versus a 2000ms serial baseline").isLessThan(1600);
            assertThat(queries.maximumConcurrent.get()).isEqualTo(4);
        } finally {
            tools.shutdownNow();
        }
    }

    @Test
    void weatherFailureIsAWarningAndDoesNotBlockDelivery() {
        ScriptedQueries queries = ScriptedQueries.available();
        queries.weather = () -> { throw new IllegalStateException("weather snapshot unavailable"); };
        List<PlanGenerationInput> inputs = new ArrayList<>();
        ExecutorService tools = Executors.newFixedThreadPool(4);
        try {
            PlanGenerator generator = (input, sink) -> {
                inputs.add(input);
                return new GeneratedPlan(Chapter4ScriptedPlanningPolicy.COMPLETE, "scripted", 1, List.of());
            };

            PlanningResult result = engine(generator, queries, properties(Duration.ofSeconds(1)), tools)
                    .plan(request(2));

            assertThat(result.terminalState()).isEqualTo(TerminalState.SUCCESS);
            assertThat(inputs).singleElement().satisfies(input -> {
                assertThat(input.planningFacts().weather().status()).isEqualTo(FactSourceStatus.FAILED);
                assertThat(input.planningFacts().warnings()).singleElement().asString()
                        .contains("weather snapshot unavailable");
            });
        } finally {
            tools.shutdownNow();
        }
    }

    @Test
    void requiredFlightFailureRetriesOnceThenGuardsBeforeGeneration() {
        ScriptedQueries queries = ScriptedQueries.available();
        queries.flights = () -> { throw new IllegalStateException("flight service down"); };
        AtomicInteger generationCalls = new AtomicInteger();
        ExecutorService tools = Executors.newFixedThreadPool(4);
        try {
            PlanGenerator generator = (input, sink) -> {
                generationCalls.incrementAndGet();
                return new GeneratedPlan(Chapter4ScriptedPlanningPolicy.COMPLETE, "unexpected", 1, List.of());
            };

            PlanningResult result = engine(generator, queries, properties(Duration.ofSeconds(1)), tools)
                    .plan(request(2));

            assertThat(result.terminalState()).isEqualTo(TerminalState.GUARDED);
            assertThat(result.stopReport().guardCode()).isEqualTo("F1_REQUIRED_FACTS");
            assertThat(result.stopReport().evidence()).contains("flight service down");
            assertThat(queries.flightCalls.get()).isEqualTo(2);
            assertThat(generationCalls).hasValue(0);
        } finally {
            tools.shutdownNow();
        }
    }

    @Test
    void lateWeatherResultCannotReplaceTheTimedOutSnapshot() throws Exception {
        ScriptedQueries queries = ScriptedQueries.available();
        CountDownLatch releaseLateResult = new CountDownLatch(1);
        CountDownLatch lateResultFinished = new CountDownLatch(1);
        queries.weather = () -> {
            boolean released = false;
            while (!released) {
                try {
                    released = releaseLateResult.await(2, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    // Deliberately emulate a source which ignores cancellation and returns late.
                }
            }
            lateResultFinished.countDown();
            return ScriptedQueries.WEATHER;
        };
        List<PlanGenerationInput> inputs = new ArrayList<>();
        ExecutorService tools = Executors.newFixedThreadPool(4);
        try {
            PlanGenerator generator = (input, sink) -> {
                inputs.add(input);
                return new GeneratedPlan(Chapter4ScriptedPlanningPolicy.COMPLETE, "scripted", 1, List.of());
            };

            PlanningResult result = engine(generator, queries, properties(Duration.ofMillis(80)), tools)
                    .plan(request(2));
            PlanningFacts acceptedSnapshot = inputs.get(0).planningFacts();
            releaseLateResult.countDown();

            assertThat(lateResultFinished.await(1, TimeUnit.SECONDS)).isTrue();
            assertThat(result.terminalState()).isEqualTo(TerminalState.SUCCESS);
            assertThat(acceptedSnapshot.weather().status()).isEqualTo(FactSourceStatus.TIMED_OUT);
            assertThat(acceptedSnapshot.weather().data()).isEmpty();
        } finally {
            releaseLateResult.countDown();
            tools.shutdownNow();
        }
    }

    @Test
    void feedbackRoundsReuseOneFactSnapshotAndNeverQueryAgain() {
        ScriptedQueries queries = ScriptedQueries.available();
        List<PlanGenerationInput> inputs = new ArrayList<>();
        ExecutorService tools = Executors.newFixedThreadPool(4);
        try {
            PlanGenerator generator = (input, sink) -> {
                inputs.add(input);
                TripPlan plan = input.round() == 1
                        ? Chapter4ScriptedPlanningPolicy.INCOMPLETE : Chapter4ScriptedPlanningPolicy.COMPLETE;
                return new GeneratedPlan(plan, "scripted", 1, List.of());
            };

            PlanningResult result = engine(generator, queries, properties(Duration.ofSeconds(1)), tools)
                    .plan(request(2));

            assertThat(result.terminalState()).isEqualTo(TerminalState.SUCCESS);
            assertThat(inputs).hasSize(2);
            assertThat(inputs.get(1).planningFacts()).isSameAs(inputs.get(0).planningFacts());
            assertThat(queries.flightCalls).hasValue(1);
            assertThat(queries.hotelCalls).hasValue(1);
            assertThat(queries.attractionCalls).hasValue(1);
            assertThat(queries.weatherCalls).hasValue(1);
        } finally {
            tools.shutdownNow();
        }
    }

    @Test
    void everyFactCompletionIsObservableBeforeGenerationAndDegradationKeepsItsReason() {
        ScriptedQueries queries = ScriptedQueries.available();
        queries.weather = () -> { throw new IllegalStateException("weather classroom failure"); };
        List<PlanningEvent> events = new java.util.concurrent.CopyOnWriteArrayList<>();
        ExecutorService tools = Executors.newFixedThreadPool(4);
        try {
            PlanningResult result = engine(successGenerator(), queries, properties(Duration.ofSeconds(1)), tools)
                    .plan(request(2), events::add);

            assertThat(result.terminalState()).isEqualTo(TerminalState.SUCCESS);
            List<PlanningEvent> completions = events.stream()
                    .filter(event -> event.type() == PlanningEventType.TOOL_CALLED)
                    .filter(event -> "COMPLETED".equals(event.details().get("phase")))
                    .toList();
            assertThat(completions).extracting(event -> event.details().get("nodeId"))
                    .containsExactlyInAnyOrder("flights", "hotels", "attractions", "weather");
            assertThat(completions.stream().filter(event -> "weather".equals(event.details().get("nodeId"))))
                    .singleElement().satisfies(event -> {
                        assertThat(event.details().get("outcome")).isEqualTo("DEGRADED");
                        assertThat(event.details().get("reason").toString()).contains("weather classroom failure");
                    });
            int generationStarted = java.util.stream.IntStream.range(0, events.size())
                    .filter(index -> events.get(index).type() == PlanningEventType.ROUND_STARTED)
                    .findFirst().orElseThrow();
            assertThat(java.util.stream.IntStream.range(0, events.size())
                    .filter(index -> events.get(index).type() == PlanningEventType.TOOL_CALLED)
                    .filter(index -> "COMPLETED".equals(events.get(index).details().get("phase")))
                    .max().orElseThrow()).isLessThan(generationStarted);
        } finally {
            tools.shutdownNow();
        }
    }

    private TravelPlanningEngine engine(PlanGenerator generator, PlanningFactQueries queries,
                                        PlanningFactProperties properties, ExecutorService tools) {
        return new TravelPlanningEngine(generator, new BasicContractReview(), new TripPlanFormatter(),
                new TripPlanConstraintReview(List.of()), request -> PlanningPreflightResult.proceed(),
                new PlanningGuardrails(new PlanningProperties()),
                new EstimatedTokenCounter(new ObjectMapper().findAndRegisterModules()), Clock.systemUTC(),
                new RetrySleeper(), (request, round) -> false, queries, properties, tools);
    }

    private PlanningFactProperties properties(Duration nodeTimeout) {
        PlanningFactProperties properties = new PlanningFactProperties();
        properties.setNodeTimeout(nodeTimeout);
        properties.setGroupTimeout(nodeTimeout.multipliedBy(2));
        return properties;
    }

    private PlanGenerator successGenerator() {
        return (input, sink) -> new GeneratedPlan(
                Chapter4ScriptedPlanningPolicy.COMPLETE, "scripted", 1, List.of());
    }

    private PlanRequest request(int maxRounds) {
        TripPlan fixture = Chapter4ScriptedPlanningPolicy.COMPLETE;
        return new PlanRequest(fixture.origin(), fixture.destination(), fixture.startDate(), fixture.days(),
                new BigDecimal("5000"), "culture", new BigDecimal("600"), maxRounds);
    }

    private static final class ScriptedQueries implements PlanningFactQueries {
        private static final List<FlightFact> FLIGHTS = List.of(new FlightFact("F1", "A", "B",
                OffsetDateTime.parse("2026-10-01T08:00:00+08:00"),
                OffsetDateTime.parse("2026-10-01T10:00:00+08:00"), BigDecimal.TEN));
        private static final List<HotelFact> HOTELS = List.of(
                new HotelFact("H1", "B", "center", BigDecimal.TEN, new BigDecimal("4.8")));
        private static final List<AttractionFact> ATTRACTIONS = List.of(
                new AttractionFact("A1", "S1", List.of(), "B", "center", BigDecimal.ZERO,
                        "09:00-17:00", List.of(), BigDecimal.ONE));
        private static final List<WeatherFact> WEATHER = List.of(
                new WeatherFact("B", LocalDate.parse("2026-10-01"), "sunny", 18, 25, 10));

        private Supplier<List<FlightFact>> flights = () -> FLIGHTS;
        private Supplier<List<HotelFact>> hotels = () -> HOTELS;
        private Supplier<List<AttractionFact>> attractions = () -> ATTRACTIONS;
        private Supplier<List<WeatherFact>> weather = () -> WEATHER;
        private final AtomicInteger flightCalls = new AtomicInteger();
        private final AtomicInteger hotelCalls = new AtomicInteger();
        private final AtomicInteger attractionCalls = new AtomicInteger();
        private final AtomicInteger weatherCalls = new AtomicInteger();
        private final AtomicInteger concurrent = new AtomicInteger();
        private final AtomicInteger maximumConcurrent = new AtomicInteger();
        private long delayMillis;

        static ScriptedQueries available() { return new ScriptedQueries(); }

        @Override public List<FlightFact> flights(PlanRequest request) {
            flightCalls.incrementAndGet(); return invoke(flights);
        }
        @Override public List<HotelFact> hotels(PlanRequest request) {
            hotelCalls.incrementAndGet(); return invoke(hotels);
        }
        @Override public List<AttractionFact> attractions(PlanRequest request) {
            attractionCalls.incrementAndGet(); return invoke(attractions);
        }
        @Override public List<WeatherFact> weather(PlanRequest request) {
            weatherCalls.incrementAndGet(); return invoke(weather);
        }

        private <T> List<T> invoke(Supplier<List<T>> supplier) {
            int active = concurrent.incrementAndGet();
            maximumConcurrent.accumulateAndGet(active, Math::max);
            try {
                if (delayMillis > 0) Thread.sleep(delayMillis);
                return supplier.get();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted", exception);
            } finally {
                concurrent.decrementAndGet();
            }
        }
    }
}
