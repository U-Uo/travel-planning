package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.looptrip.graph.LightGraph;
import org.junit.jupiter.api.Test;

class TravelPlanningGraphReplayTests {

    @Test
    void graphHasEightBusinessNodesSixteenEdgesOneJoinAndOneWaitPoint() {
        var definition = engine(new Chapter4ScriptedPlanningPolicy(
                Chapter4ScriptedPlanningPolicy.Scenario.SUCCESS)).graphDefinition();

        assertThat(definition.startNode()).isEqualTo(TravelPlanningEngine.PREFLIGHT_NODE);
        assertThat(definition.nodes()).extracting(node -> node.id())
                .containsExactly("preflight", "flights", "hotels", "attractions", "weather",
                        "generate", "validate", "awaitUser");
        assertThat(definition.edges()).hasSize(16);
        assertThat(definition.interrupt()).isNotNull();
        assertThat(definition.interrupt().nodeId()).isEqualTo("awaitUser");
        assertThat(definition.joins()).singleElement().satisfies(join -> {
            assertThat(join.sources()).containsExactly("flights", "hotels", "attractions", "weather");
            assertThat(join.target()).isEqualTo("generate");
        });
        assertThat(definition.edges()).anySatisfy(edge -> {
            assertThat(edge.from()).isEqualTo("preflight");
            assertThat(edge.to()).isEqualTo(LightGraph.END);
        });
        assertThat(definition.maxSteps()).isEqualTo(25);
    }

    @Test
    void onePassPathGeneratesAndValidatesOnce() {
        Chapter4ScriptedPlanningPolicy generator = new Chapter4ScriptedPlanningPolicy(
                Chapter4ScriptedPlanningPolicy.Scenario.SUCCESS);
        List<PlanningEvent> pushed = new ArrayList<>();

        PlanningResult result = engine(generator).plan(request(3), pushed::add);

        assertThat(result.terminalState()).isEqualTo(TerminalState.SUCCESS);
        assertThat(result.roundSnapshots()).hasSize(1);
        assertThat(generator.calls()).hasSize(1);
        assertThat(pushed).extracting(PlanningEvent::type).containsSubsequence(
                PlanningEventType.PREFLIGHT_PASSED,
                PlanningEventType.ROUND_STARTED,
                PlanningEventType.GENERATION_COMPLETED,
                PlanningEventType.REVIEW_COMPLETED,
                PlanningEventType.PLANNING_FINISHED);
    }

    @Test
    void feedbackPathCarriesTheStoredRoundFeedbackIntoOneRevision() {
        Chapter4ScriptedPlanningPolicy generator = new Chapter4ScriptedPlanningPolicy(
                Chapter4ScriptedPlanningPolicy.Scenario.FEEDBACK);

        PlanningResult result = engine(generator).plan(request(3));

        assertThat(result.terminalState()).isEqualTo(TerminalState.SUCCESS);
        assertThat(result.roundSnapshots()).hasSize(2);
        assertThat(generator.calls()).hasSize(2);
        assertThat(generator.calls().get(1).previousPlan()).isEqualTo(result.roundSnapshots().get(0).tripPlan());
        assertThat(generator.calls().get(1).previousProblems()).isEqualTo(result.roundSnapshots().get(0).feedback());
        assertThat(result.roundSnapshots()).extracting(RoundSnapshot::passed).containsExactly(false, true);
    }

    @Test
    void preflightFailureEndsBeforeGenerate() {
        AtomicInteger calls = new AtomicInteger();
        PlanGenerator generator = (input, sink) -> {
            calls.incrementAndGet();
            throw new AssertionError("generation must not start after preflight rejection");
        };
        StopReport report = new StopReport("P0_UNSUPPORTED", "unsupported destination", "no facts", "start a new session");
        PlanningPreflight stopped = ignored -> PlanningPreflightResult.stopped(TerminalState.UNSUPPORTED, report);
        TravelPlanningEngine engine = new TravelPlanningEngine(generator, new BasicContractReview(),
                new TripPlanFormatter(), new TripPlanConstraintReview(List.of()), stopped,
                new PlanningGuardrails(new PlanningProperties()),
                new EstimatedTokenCounter(new ObjectMapper().findAndRegisterModules()), Clock.systemUTC(),
                new RetrySleeper(), (ignored, round) -> false);

        PlanningResult result = engine.plan(request(3));

        assertThat(result.terminalState()).isEqualTo(TerminalState.UNSUPPORTED);
        assertThat(result.roundsUsed()).isZero();
        assertThat(calls).hasValue(0);
    }

    private TravelPlanningEngine engine(PlanGenerator generator) {
        return new TravelPlanningEngine(generator, new BasicContractReview(), new TripPlanFormatter(),
                new TripPlanConstraintReview(List.of()));
    }

    private PlanRequest request(int maxRounds) {
        TripPlan fixture = Chapter4ScriptedPlanningPolicy.COMPLETE;
        return new PlanRequest(fixture.origin(), fixture.destination(), LocalDate.parse("2026-10-01"), 3,
                new BigDecimal("5000"), "文化景点", new BigDecimal("600"), maxRounds);
    }
}
