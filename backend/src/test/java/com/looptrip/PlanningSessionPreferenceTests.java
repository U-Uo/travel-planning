package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlanningSessionPreferenceTests {
    @TempDir Path directory;

    @Test
    void acceptedRevisionDiffIsRecordedAndThirdSessionEmitsCandidate() {
        PreferenceProperties preferenceProperties = new PreferenceProperties();
        preferenceProperties.setDirectory(directory.toString());
        PreferenceService preferences = new PreferenceService(
                new UserProfileFileRepository(new ObjectMapper().findAndRegisterModules(), preferenceProperties),
                new PromotionPolicy(preferenceProperties), preferenceProperties, Clock.systemUTC());
        TravelPlanningEngine engine = mock(TravelPlanningEngine.class);
        PlanningResult result = new PlanningResult(Chapter4ScriptedPlanningPolicy.COMPLETE, "# plan", "model", 1,
                PlanningStatus.COMPLETED, "完成", 1, List.of(), List.of(), List.of(), List.of());
        when(engine.plan(any(), any(PlanningEventSink.class))).thenReturn(result);
        when(engine.plan(any(), any(PlanningSeed.class), any(PlanningEventSink.class))).thenReturn(result);
        PlanningSessionService sessions = new PlanningSessionService(engine, new PlanningEventSanitizer(),
                Runnable::run, mock(ScheduledExecutorService.class), Duration.ofSeconds(15), null,
                new RevisionPolicy(), new SessionProperties(), Clock.systemUTC(),
                utterance -> PlanningIntent.unknown("unused"), new PlanningIntentGate(),
                (question, request) -> "unused", preferences);

        String thirdId = null;
        for (int index = 1; index <= 3; index++) {
            String id = sessions.start(request(), "learning-user");
            sessions.revise(id, new RevisionRequest(null, null, null, null,
                    new BigDecimal("6000"), null, null, null, null));
            thirdId = id;
        }

        UserPreferenceData profile = preferences.export("learning-user");
        assertThat(profile.revisions()).hasSize(3).allSatisfy(record -> {
            assertThat(record.field()).isEqualTo("budget");
            assertThat(record.direction()).isEqualTo("INCREASE");
        });
        assertThat(sessions.snapshot(thirdId).events())
                .anySatisfy(event -> assertThat(event.type()).isEqualTo(PlanningEventType.PREFERENCE_LEARNED));
    }

    private PlanRequest request() {
        return new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
                new BigDecimal("5000"), "", new BigDecimal("600"), 3, List.of());
    }
}
