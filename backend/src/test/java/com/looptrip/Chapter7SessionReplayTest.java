package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class Chapter7SessionReplayTest {
    @Test
    void eventsAreOrderedSanitizedAndCarryTheirRealRoundNumbers() {
        Replay replay = replay();
        String id = replay.startAndReviseThenRollback();
        List<PlanningStreamEvent> events = replay.controller.snapshot(id).events();

        assertInOrder(events, PlanningEventType.ROUND_STARTED, PlanningEventType.REVIEW_COMPLETED,
                PlanningEventType.INTENT_RECOGNIZED, PlanningEventType.REVISION_STARTED,
                PlanningEventType.ROLLBACK_COMPLETED);
        assertThat(events.stream().filter(event -> event.type() == PlanningEventType.ROUND_STARTED)
                .map(PlanningStreamEvent::round)).containsExactly(1, 2, 1);
        assertThat(events).allSatisfy(event -> assertThat(event.toString())
                .doesNotContain("apiKey", "prompt", "stackTrace", "constraintResults", "Internal"));
    }

    @Test
    void revisionUsesFewerEstimatedTokensThanReplanningTwoVersionsFromScratch() {
        Replay revision = replay();
        String id = revision.startAndConfirmRevision();
        long revisionTokens = revision.controller.snapshot(id).versions().stream()
                .mapToLong(VersionSummary::estimatedTokens).sum();

        Replay freshOne = replay();
        String freshId1 = freshOne.controller.ask(request()).getBody().sessionId();
        freshOne.controller.resume(freshId1,
                new PlanningResumeRequest(PlanningResumeAction.SATISFIED, null));
        long freshTokens1 = freshOne.controller.snapshot(freshId1).versions().get(0).estimatedTokens();
        Replay freshTwo = replay();
        String freshId2 = freshTwo.controller.ask(request()).getBody().sessionId();
        freshTwo.controller.resume(freshId2,
                new PlanningResumeRequest(PlanningResumeAction.SATISFIED, null));
        long freshTokens2 = freshTwo.controller.snapshot(freshId2).versions().get(0).estimatedTokens();
        long replanTokens = freshTokens1 + freshTokens2;

        assertThat(revisionTokens).isLessThan(replanTokens);
        System.out.printf("CH7_REVISION_COST revisionTokens=%d replanTokens=%d savingPercent=%.2f%%%n",
                revisionTokens, replanTokens, 100.0 * (replanTokens - revisionTokens) / replanTokens);
    }

    @Test
    void planningRevisionConfirmationAndRollbackHaveExactCallCounts() {
        Replay replay = replay();
        String id = replay.controller.ask(request()).getBody().sessionId();
        assertThat(replay.generator.callCount()).isEqualTo(2);

        PlanningChatResponse pending = replay.controller.chat(id,
                new PlanningChatRequest("预算改成6000", false));
        assertThat(pending.decision()).isEqualTo(PlanningIntentGateDecisionType.AWAITING_CONFIRMATION);
        assertThat(replay.generator.callCount()).isEqualTo(2);

        replay.controller.chat(id, new PlanningChatRequest("", true));
        assertThat(replay.generator.callCount()).isEqualTo(3);
        replay.controller.resume(id, new PlanningResumeRequest(PlanningResumeAction.SATISFIED, null));
        assertThat(replay.generator.callCount()).isEqualTo(3);
        replay.controller.rollback(id, 1);
        assertThat(replay.generator.callCount()).isEqualTo(3);
    }

    private void assertInOrder(List<PlanningStreamEvent> events, PlanningEventType... types) {
        int cursor = -1;
        for (PlanningEventType type : types) {
            int found = -1;
            for (int i = cursor + 1; i < events.size(); i++) if (events.get(i).type() == type) { found = i; break; }
            assertThat(found).as("event %s after index %s", type, cursor).isGreaterThan(cursor);
            cursor = found;
        }
    }

    private Replay replay() {
        Chapter7ScriptedGenerator generator = new Chapter7ScriptedGenerator();
        TravelPlanningEngine engine = engine(generator);
        PlanningIntentRecognizer recognizer = utterance -> new PlanningIntent(
                PlanningIntentAction.REVISE_BUDGET,
                new PlanningIntentSlots(new BigDecimal("6000"), null, List.of(), null, null, null, null),
                "把总预算从 5000 调整为 6000");
        PlanningSessionService sessions = new PlanningSessionService(engine, new PlanningEventSanitizer(),
                Runnable::run, mock(ScheduledExecutorService.class), Duration.ofSeconds(15), null,
                new RevisionPolicy(), new SessionProperties(), Clock.systemUTC(), recognizer,
                new PlanningIntentGate(), (question, current) -> "answer");
        return new Replay(generator, sessions, new PlanController(sessions));
    }

    private TravelPlanningEngine engine(PlanGenerator generator) {
        PlanningProperties properties = new PlanningProperties();
        properties.setMaxTokens(100_000);
        properties.setMaxDuration(Duration.ofMinutes(5));
        return new TravelPlanningEngine(generator, new BasicContractReview(), new TripPlanFormatter(),
                new TripPlanConstraintReview(List.of()), request -> PlanningPreflightResult.proceed(),
                new PlanningGuardrails(properties),
                new EstimatedTokenCounter(new ObjectMapper().findAndRegisterModules()),
                Clock.systemUTC(), new RetrySleeper(), (request, round) -> false);
    }

    private static PlanRequest request() {
        return new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
                new BigDecimal("5000"), "文化", new BigDecimal("600"), 3, List.of());
    }

    private record Replay(Chapter7ScriptedGenerator generator, PlanningSessionService sessions,
                          PlanController controller) {
        String startAndConfirmRevision() {
            String id = controller.ask(request()).getBody().sessionId();
            controller.resume(id, new PlanningResumeRequest(PlanningResumeAction.SATISFIED, null));
            controller.chat(id, new PlanningChatRequest("预算改成6000", false));
            controller.chat(id, new PlanningChatRequest("", true));
            controller.resume(id, new PlanningResumeRequest(PlanningResumeAction.SATISFIED, null));
            return id;
        }

        String startAndReviseThenRollback() {
            String id = startAndConfirmRevision();
            controller.rollback(id, 1);
            return id;
        }
    }
}
