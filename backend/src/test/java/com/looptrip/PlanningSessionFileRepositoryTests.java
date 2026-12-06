package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlanningSessionFileRepositoryTests {
    @TempDir java.nio.file.Path directory;

    @Test
    void savesAndRestoresVersionChainAsJson() {
        PlanningSessionFileRepository repository = new PlanningSessionFileRepository(
                new ObjectMapper().findAndRegisterModules(), directory.toString());
        PlanRequest request = new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
                java.math.BigDecimal.valueOf(5000), "文化", java.math.BigDecimal.valueOf(600), 3);
        PlanningSession session = new PlanningSession("session-1", request, Instant.parse("2026-10-01T00:00:00Z"));
        session.running();
        session.completed(new PlanningResult(Chapter4ScriptedPlanningPolicy.COMPLETE, "# v1", "model", 1,
                PlanningStatus.COMPLETED, "完成", 1, List.of(), List.of(), List.of(), List.of()));

        repository.save(session);
        PlanningSession restored = repository.loadAll().get(0);

        assertThat(restored.state()).isEqualTo(PlanningSessionState.CLOSED);
        assertThat(restored.activePlanningVersion().result().answer()).isEqualTo("# v1");
        assertThat(restored.availableVersions()).containsExactly(1);
    }

    @Test
    void interruptedRevisionRestoresAsCancelledAndKeepsPreviousVersion() {
        PlanningSessionFileRepository repository = new PlanningSessionFileRepository(
                new ObjectMapper().findAndRegisterModules(), directory.toString());
        PlanRequest request = new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
                java.math.BigDecimal.valueOf(5000), "文化", java.math.BigDecimal.valueOf(600), 3);
        PlanningSession session = new PlanningSession("session-revising", request,
                Instant.parse("2026-10-01T00:00:00Z"));
        session.running();
        session.completed(new PlanningResult(Chapter4ScriptedPlanningPolicy.COMPLETE, "# v1", "model", 1,
                PlanningStatus.COMPLETED, "完成", 1, List.of(), List.of(), List.of(), List.of()));
        session.beginRevision(request, new PlanningRequestDiff(java.util.Map.of("budget",
                new PlanningRequestDiff.Change(5000, 6000))));

        repository.save(session);
        PlanningSession restored = repository.loadAll().get(0);

        assertThat(restored.state()).isEqualTo(PlanningSessionState.CLOSED);
        assertThat(restored.terminalState()).isEqualTo(TerminalState.CANCELLED);
        assertThat(restored.activePlanningVersion().result().answer()).isEqualTo("# v1");
        assertThat(restored.availableVersions()).containsExactly(1);
    }

    @Test
    void awaitingSessionKeepsServerCheckpointAcrossRepositoryRestart() {
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        PlanningSessionFileRepository repository = new PlanningSessionFileRepository(mapper, directory.toString());
        PlanRequest request = new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
                java.math.BigDecimal.valueOf(5000), "文化", java.math.BigDecimal.valueOf(600), 3);
        PlanningSession session = new PlanningSession("session-awaiting", request,
                Instant.parse("2026-10-01T00:00:00Z"));
        PlanningGraphSnapshot graphSnapshot = new PlanningGraphSnapshot(1, "awaitUser",
                mapper.createObjectNode().put("marker", "checkpoint"));
        session.awaiting(new PlanningResult(Chapter4ScriptedPlanningPolicy.COMPLETE, "# waiting", "model", 1,
                PlanningStatus.AWAITING_USER, "waiting", 1, List.of(), List.of(), List.of(), List.of(),
                null, null), graphSnapshot);

        repository.save(session);
        PlanningSession restored = new PlanningSessionFileRepository(mapper, directory.toString()).loadAll().get(0);

        assertThat(restored.state()).isEqualTo(PlanningSessionState.AWAITING_USER);
        assertThat(restored.graphSnapshot()).isEqualTo(graphSnapshot);
        assertThat(restored.snapshot().result().answer()).isEqualTo("# waiting");
    }
}
