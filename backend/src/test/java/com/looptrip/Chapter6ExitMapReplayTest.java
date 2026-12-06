package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class Chapter6ExitMapReplayTest {
    private final TravelDataService data = ConstraintCheckFixtures.data();
    private final PlanningPreflight realPreflight = new PlanningPreflightService(data);

    @Test
    void parametersAndPreflightExits() {
        Chapter6ReplayClock clock = new Chapter6ReplayClock();
        Chapter6ScriptedGenerator generator = new Chapter6ScriptedGenerator(clock);
        TravelPlanningEngine engine = engine(generator, clock, defaults(), 1000, realPreflight, neverCancel());
        assertThatThrownBy(() -> engine.plan(request("杭州", "0", "600", 3, List.of())))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(generator.callCount()).isZero();
        print("PARAMETER_ERROR", null, 0, generator.callCount());

        assertPreflight(engine.plan(request("火星", "5000", "600", 3, List.of())), TerminalState.UNSUPPORTED, "P0_UNSUPPORTED", generator);
        assertPreflight(engine.plan(request("杭州", "5000", "600", 3, List.of("不存在景点"))), TerminalState.INFEASIBLE, "P1_INFEASIBLE", generator);
        assertPreflight(engine.plan(request("杭州", "5000", "300", 3, List.of())), TerminalState.INFEASIBLE, "P1_INFEASIBLE", generator);
        assertPreflight(engine.plan(request("杭州", "2000", "600", 3, List.of())), TerminalState.INFEASIBLE, "P1_INFEASIBLE", generator);
    }

    @Test
    void successExits() {
        Chapter6ReplayClock oneClock = new Chapter6ReplayClock();
        Chapter6ScriptedGenerator one = new Chapter6ScriptedGenerator(oneClock,
                Chapter6ScriptedGenerator.Step.plan(Chapter4ScriptedPlanningPolicy.COMPLETE, 1000));
        PlanningResult oneResult = engine(one, oneClock, defaults(), 1000, realPreflight, neverCancel())
                .plan(request("杭州", "5000", "600", 3, List.of()));
        assertExit(oneResult, TerminalState.SUCCESS, 1, 1, one, null);

        PlanRequest convergeRequest = request("杭州", "2800", "700", 5, List.of("灵隐寺"));
        Chapter6ReplayClock clock = new Chapter6ReplayClock();
        Chapter6ScriptedGenerator generator = new Chapter6ScriptedGenerator(clock,
                Chapter6ScriptedGenerator.Step.plan(plan("西湖湖滨课程酒店", "西湖风景名胜区"), 1000),
                Chapter6ScriptedGenerator.Step.plan(plan("龙井课程客栈", "灵隐飞来峰景区"), 1000),
                Chapter6ScriptedGenerator.Step.plan(plan("武林广场课程酒店", "灵隐飞来峰景区"), 1000));
        PlanningResult result = engine(generator, clock, defaults(), 1000, realPreflight, neverCancel()).plan(convergeRequest);
        assertExit(result, TerminalState.SUCCESS, 3, 3, generator, null);
        assertThat(result.roundSnapshots()).extracting(snapshot -> snapshot.problems().isEmpty())
                .containsExactly(false, false, true);
    }

    @Test
    void guardedExits() {
        PlanRequest c6Request = request("杭州", "5000", "700", 5, List.of("灵隐寺"));
        Chapter6ReplayClock g1Clock = new Chapter6ReplayClock();
        Chapter6ScriptedGenerator g1 = new Chapter6ScriptedGenerator(g1Clock,
                Chapter6ScriptedGenerator.Step.plan(plan("武林广场课程酒店", "西湖风景名胜区"), 1000),
                Chapter6ScriptedGenerator.Step.plan(plan("武林广场课程酒店", "西湖风景名胜区"), 1000));
        assertExit(engine(g1, g1Clock, defaults(), 1000, realPreflight, neverCancel()).plan(c6Request),
                TerminalState.GUARDED, 2, 2, g1, "G1_NO_PROGRESS");

        PlanningProperties tokenProps = defaults(); tokenProps.setMaxTokens(7000);
        Chapter6ReplayClock g2Clock = new Chapter6ReplayClock();
        Chapter6ScriptedGenerator g2 = new Chapter6ScriptedGenerator(g2Clock,
                Chapter6ScriptedGenerator.Step.plan(plan("龙井课程客栈", "西湖风景名胜区"), 1000),
                Chapter6ScriptedGenerator.Step.plan(plan("西湖湖滨课程酒店", "西湖风景名胜区"), 1000));
        PlanningResult g2Result = engine(g2, g2Clock, tokenProps, 3000, realPreflight, neverCancel())
                .plan(request("杭州", "2300", "700", 5, List.of()));
        assertExit(g2Result, TerminalState.GUARDED, 2, 2, g2, "G2_TOKEN_BUDGET");
        assertThat(g2Result.roundSnapshots()).extracting(RoundSnapshot::estimatedTokens).containsExactly(3000L, 3000L);

        PlanningProperties timeProps = defaults(); timeProps.setMaxDuration(Duration.ofMillis(10_000));
        Chapter6ReplayClock g3Clock = new Chapter6ReplayClock();
        Chapter6ScriptedGenerator g3 = new Chapter6ScriptedGenerator(g3Clock,
                Chapter6ScriptedGenerator.Step.plan(plan("龙井课程客栈", "西湖风景名胜区"), 4000),
                Chapter6ScriptedGenerator.Step.plan(plan("西湖湖滨课程酒店", "西湖风景名胜区"), 4000));
        PlanningResult g3Result = engine(g3, g3Clock, timeProps, 100, realPreflight, neverCancel())
                .plan(request("杭州", "2300", "700", 5, List.of()));
        assertExit(g3Result, TerminalState.GUARDED, 2, 2, g3, "G3_TOTAL_TIME");
        assertThat(g3Result.roundSnapshots()).extracting(RoundSnapshot::roundElapsedMs).containsExactly(4000L, 4000L);

        Chapter6ReplayClock g4Clock = new Chapter6ReplayClock();
        Chapter6ScriptedGenerator g4 = new Chapter6ScriptedGenerator(g4Clock,
                Chapter6ScriptedGenerator.Step.plan(plan("龙井课程客栈", "西湖风景名胜区"), 1000),
                Chapter6ScriptedGenerator.Step.plan(plan("西湖湖滨课程酒店", "西湖风景名胜区"), 1000),
                Chapter6ScriptedGenerator.Step.plan(plan("龙井课程客栈", "西湖风景名胜区"), 1000));
        assertExit(engine(g4, g4Clock, defaults(), 100, realPreflight, neverCancel())
                        .plan(request("杭州", "2300", "700", 3, List.of())),
                TerminalState.GUARDED, 3, 3, g4, "G4_MAX_ROUNDS");
    }

    @Test
    void technicalRetryExits() {
        Chapter6ReplayClock clock = new Chapter6ReplayClock();
        Chapter6ScriptedGenerator generator = new Chapter6ScriptedGenerator(clock,
                Chapter6ScriptedGenerator.Step.failure("HTTP 429", 0),
                Chapter6ScriptedGenerator.Step.failure("HTTP 429", 0),
                Chapter6ScriptedGenerator.Step.plan(Chapter4ScriptedPlanningPolicy.COMPLETE, 1000));
        PlanningResult result = engine(generator, clock, defaults(), 1000, realPreflight, neverCancel())
                .plan(request("杭州", "5000", "600", 3, List.of()));
        assertExit(result, TerminalState.SUCCESS, 1, 3, generator, null);

        Chapter6ReplayClock failedClock = new Chapter6ReplayClock();
        Chapter6ScriptedGenerator failed = new Chapter6ScriptedGenerator(failedClock,
                Chapter6ScriptedGenerator.Step.failure("HTTP 503", 0),
                Chapter6ScriptedGenerator.Step.failure("HTTP 503", 0),
                Chapter6ScriptedGenerator.Step.failure("HTTP 503", 0));
        assertThatThrownBy(() -> engine(failed, failedClock, defaults(), 1000, realPreflight, neverCancel())
                .plan(request("杭州", "5000", "600", 3, List.of())))
                .isInstanceOf(ModelCallException.class)
                .satisfies(error -> assertThat(new ApiExceptionHandler().modelCallFailed((ModelCallException) error)
                        .getStatusCode().value()).isEqualTo(502));
        assertThat(failed.callCount()).isEqualTo(3);
        System.out.println("TECHNICAL_FAILURE terminal=HTTP_502 calls=3 guarded=false");
    }

    @Test
    void cancelledExit() {
        Chapter6ReplayClock clock = new Chapter6ReplayClock();
        Chapter6ScriptedGenerator generator = new Chapter6ScriptedGenerator(clock,
                Chapter6ScriptedGenerator.Step.plan(plan("武林广场课程酒店", "西湖风景名胜区"), 1000));
        PlanningCancellationSignal cancelBeforeRoundTwo = (request, nextRound) -> nextRound >= 2;
        PlanningResult result = engine(generator, clock, defaults(), 1000, realPreflight, cancelBeforeRoundTwo)
                .plan(request("杭州", "5000", "700", 5, List.of("灵隐寺")));
        assertExit(result, TerminalState.CANCELLED, 1, 1, generator, "G0_CANCELLED");
        assertThat(result.tripPlan()).isNotNull();
    }

    private TravelPlanningEngine engine(Chapter6ScriptedGenerator generator, Chapter6ReplayClock clock,
                                        PlanningProperties properties, long estimatedTokens,
                                        PlanningPreflight preflight, PlanningCancellationSignal cancellation) {
        EstimatedTokenCounter tokenCounter = new EstimatedTokenCounter(new ObjectMapper().findAndRegisterModules()) {
            @Override public long estimateCharactersAsTokens(PlanGenerationInput input, GeneratedPlan output) {
                return estimatedTokens;
            }
        };
        return new TravelPlanningEngine(generator, new BasicContractReview(), new TripPlanFormatter(), constraints(),
                preflight, new PlanningGuardrails(properties), tokenCounter, clock,
                new RetrySleeper() { @Override public void sleep(long millis) { } }, cancellation);
    }

    private TripPlanConstraintReview constraints() {
        ConstraintProperties values = new ConstraintProperties();
        return new TripPlanConstraintReview(List.of(new C1BudgetCheck(data), new C2TimeConflictCheck(),
                new C3ClosedDayCheck(data), new C4OpeningHoursCheck(data), new C5RouteContinuityCheck(values),
                new C6MustVisitCheck(data), new C7DailyPaceCheck(values)));
    }

    private TripPlan plan(String hotelName, String firstAttraction) {
        TripPlan base = Chapter4ScriptedPlanningPolicy.COMPLETE;
        List<DailyPlan> days = new ArrayList<>();
        for (int index = 0; index < base.dailyPlans().size(); index++) {
            DailyPlan source = base.dailyPlans().get(index);
            List<PlanActivity> activities = index == 0
                    ? List.of(new PlanActivity(firstAttraction, "ATTRACTION", java.time.LocalTime.of(9, 0),
                    java.time.LocalTime.of(12, 0), "西湖区", BigDecimal.ZERO)) : source.activities();
            days.add(new DailyPlan(source.date(), new HotelStay(hotelName, "课程区域", BigDecimal.ZERO), activities));
        }
        return new TripPlan(base.origin(), base.destination(), base.startDate(), base.days(), base.flights(), days);
    }

    private PlanRequest request(String destination, String budget, String hotelLimit, int maxRounds, List<String> mustVisit) {
        return new PlanRequest("北京", destination, LocalDate.parse("2026-10-01"), 3,
                new BigDecimal(budget), "文化", new BigDecimal(hotelLimit), maxRounds, mustVisit);
    }

    private PlanningProperties defaults() {
        PlanningProperties value = new PlanningProperties();
        value.setMaxTokens(100_000); value.setMaxDuration(Duration.ofMinutes(5));
        value.setMultiplier(new BigDecimal("1.2")); value.setSameFingerprintLimit(2);
        return value;
    }

    private PlanningCancellationSignal neverCancel() { return (request, nextRound) -> false; }

    private void assertPreflight(PlanningResult result, TerminalState terminal, String guard,
                                 Chapter6ScriptedGenerator generator) {
        assertExit(result, terminal, 0, 0, generator, guard);
    }

    private void assertExit(PlanningResult result, TerminalState terminal, int rounds, int calls,
                            Chapter6ScriptedGenerator generator, String guard) {
        assertThat(result.terminalState()).isEqualTo(terminal);
        assertThat(result.roundsUsed()).isEqualTo(rounds);
        assertThat(generator.callCount()).isEqualTo(calls);
        assertThat(result.roundSnapshots()).hasSize(rounds);
        if (rounds > 0) assertThat(result.roundSnapshots()).allSatisfy(snapshot -> {
            assertThat(snapshot.estimatedTokens()).isPositive();
            assertThat(snapshot.roundElapsedMs()).isGreaterThanOrEqualTo(0);
        });
        result.roundSnapshots().forEach(snapshot -> System.out.printf(
                "LEDGER terminal=%s round=%d estimatedTokens=%d elapsedMs=%d hardFingerprint=%s%n",
                terminal, snapshot.round(), snapshot.estimatedTokens(), snapshot.roundElapsedMs(),
                hardFingerprint(snapshot.constraintResults())));
        if (guard == null) assertThat(result.stopReport()).isNull();
        else assertThat(result.stopReport().guardCode()).isEqualTo(guard);
        print(terminal.name(), guard, rounds, calls);
    }

    private void print(String terminal, String guard, int rounds, int calls) {
        System.out.printf("EXIT terminal=%s rounds=%d calls=%d guard=%s%n", terminal, rounds, calls,
                guard == null ? "-" : guard);
    }

    private String hardFingerprint(List<ConstraintCheckResult> results) {
        return results.stream()
                .filter(result -> result.severity() == ConstraintSeverity.HARD && !result.passed())
                .sorted(java.util.Comparator.comparing(ConstraintCheckResult::code))
                .map(result -> result.code() + "|" + result.evidence().stream().sorted()
                        .collect(java.util.stream.Collectors.joining("|")))
                .collect(java.util.stream.Collectors.joining("||"));
    }
}
