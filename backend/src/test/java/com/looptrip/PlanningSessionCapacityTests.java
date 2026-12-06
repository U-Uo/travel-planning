package com.looptrip;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlanningSessionCapacityTests {
    @TempDir java.nio.file.Path directory;

    @Test
    void rejectsNewSessionWithReasonAndSuggestionAtCapacity() {
        SessionProperties properties = new SessionProperties();
        properties.setMaxLive(1); properties.setTtl(Duration.ofMinutes(30));
        PlanningSessionService service = new PlanningSessionService(mock(TravelPlanningEngine.class),
                new PlanningEventSanitizer(), command -> { }, mock(ScheduledExecutorService.class),
                Duration.ofSeconds(15), new PlanningSessionFileRepository(new ObjectMapper().findAndRegisterModules(), directory.toString()),
                new RevisionPolicy(), properties, Clock.systemUTC());
        service.start(new PlanRequest("北京", "杭州", java.time.LocalDate.parse("2026-10-01"), 3,
                java.math.BigDecimal.valueOf(5000), "", java.math.BigDecimal.valueOf(600), 3));

        assertThatThrownBy(() -> service.start(new PlanRequest("北京", "杭州", java.time.LocalDate.parse("2026-10-01"), 3,
                java.math.BigDecimal.valueOf(5000), "", java.math.BigDecimal.valueOf(600), 3)))
                .isInstanceOf(SessionCapacityException.class)
                .hasMessageContaining("达到上限");
    }
}
