package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class Chapter8PreferenceReplayTest {
    @TempDir Path directory;

    @Test
    void threeObservationsConfirmationRecallAndOppositeDeletion() {
        PreferenceProperties properties = new PreferenceProperties();
        properties.setDirectory(directory.toString());
        properties.setMinSessions(3);
        UserProfileFileRepository repository = new UserProfileFileRepository(
                new ObjectMapper().findAndRegisterModules(), properties);
        PreferenceService service = new PreferenceService(repository, new PromotionPolicy(properties), properties,
                Clock.fixed(Instant.parse("2026-10-03T00:00:00Z"), ZoneOffset.UTC));

        PreferenceCandidate candidate = null;
        for (int index = 1; index <= 3; index++) {
            PreferenceLearningResult result = service.recordAcceptedRevision("course-demo-user", "session-" + index,
                    diff(new BigDecimal("3000"), new BigDecimal("5000")), request(new BigDecimal("5000")));
            PreferenceCandidate current = service.export("course-demo-user").candidates().get(0);
            System.out.printf("观察 %d/3：state=%s sessions=%d content=%s%n", index, current.state(),
                    current.sourceSessionIds().size(), current.content());
            if (!result.candidates().isEmpty()) candidate = result.candidates().get(0);
        }
        assertThat(candidate).isNotNull();

        PreferenceConfirmationResult confirmation = service.confirm("course-demo-user", candidate.id(), true);
        System.out.printf("确认写入：accepted=%s preference=%s condition=%s%n", confirmation.accepted(),
                confirmation.preference().content(), blank(confirmation.preference().condition()));

        UserProfile profile = service.recall("course-demo-user", request(new BigDecimal("5000")));
        PromptContext prompt = new ContextAssembler(6000).assemble(
                new PlanGenerationInput(request(new BigDecimal("5000")), 1, null, List.of()), profile);
        System.out.printf("Prompt 召回：profileCount=%d included=%s%n", profile.preferences().size(),
                prompt.includedSections().contains("USER_PROFILE"));

        PreferenceLearningResult opposite = service.recordAcceptedRevision("course-demo-user", "session-4",
                diff(new BigDecimal("5000"), new BigDecimal("3500")), request(new BigDecimal("3500")));
        System.out.printf("相反修改删除：forgotten=%d remaining=%d%n", opposite.forgotten().size(),
                service.export("course-demo-user").confirmedPreferences().size());

        assertThat(confirmation.accepted()).isTrue();
        assertThat(prompt.userMessage()).contains("总预算调整为 5000 元");
        assertThat(opposite.forgotten()).hasSize(1);
        assertThat(service.export("course-demo-user").confirmedPreferences()).isEmpty();
    }

    private PlanningRequestDiff diff(BigDecimal before, BigDecimal after) {
        return new PlanningRequestDiff(Map.of("budget", new PlanningRequestDiff.Change(before, after)));
    }

    private PlanRequest request(BigDecimal budget) {
        return new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3, budget, "",
                new BigDecimal("600"), 3, List.of());
    }

    private String blank(String value) { return value == null || value.isBlank() ? "无" : value; }
}
