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

class PreferenceServiceTests {
    @TempDir Path directory;

    @Test
    void waitsForThreeDifferentSessionsThenRequiresConfirmationAndPersists() {
        Fixture fixture = fixture(Instant.parse("2026-01-01T00:00:00Z"));
        for (int index = 1; index <= 2; index++) {
            PreferenceLearningResult result = fixture.service.recordAcceptedRevision("u1", "s" + index,
                    preferenceDiff("普通", "喜欢安静"), request("喜欢安静"));
            assertThat(result.candidates()).isEmpty();
        }
        UserPreferenceData waiting = fixture.service.export("u1");
        assertThat(waiting.candidates()).singleElement()
                .extracting(PreferenceCandidate::state).isEqualTo(PreferencePromotionState.WAIT);

        PreferenceLearningResult third = fixture.service.recordAcceptedRevision("u1", "s3",
                preferenceDiff("普通", "喜欢安静"), request("喜欢安静"));
        assertThat(third.candidates()).singleElement()
                .extracting(PreferenceCandidate::state).isEqualTo(PreferencePromotionState.CONFIRM_REQUIRED);
        assertThat(fixture.service.export("u1").confirmedPreferences()).isEmpty();

        PreferenceConfirmationResult confirmation = fixture.service.confirm("u1",
                third.candidates().get(0).id(), true);
        assertThat(confirmation.accepted()).isTrue();
        assertThat(fixture.service.export("u1").confirmedPreferences()).singleElement()
                .extracting(ConfirmedPreference::content).isEqualTo("喜欢安静");
    }

    @Test
    void repeatedChangesInOneSessionCountOnce() {
        Fixture fixture = fixture(Instant.parse("2026-01-01T00:00:00Z"));
        fixture.service.recordAcceptedRevision("u1", "same-session",
                preferenceDiff("普通", "安静"), request("安静"));
        fixture.service.recordAcceptedRevision("u1", "same-session",
                preferenceDiff("安静", "更安静"), request("更安静"));

        assertThat(fixture.service.export("u1").revisions()).hasSize(1);
        assertThat(fixture.service.export("u1").candidates()).singleElement()
                .satisfies(candidate -> assertThat(candidate.sourceSessionIds()).containsExactly("same-session"));
    }

    @Test
    void decaysAfterNinetyOneDaysAndRecallEntersPrompt() {
        Instant learnedAt = Instant.parse("2026-01-01T00:00:00Z");
        Fixture first = fixture(learnedAt);
        PreferenceCandidate candidate = observeThree(first.service, "u1", "喜欢安静");
        first.service.confirm("u1", candidate.id(), true);

        Fixture later = fixture(learnedAt.plus(java.time.Duration.ofDays(91)));
        ProfileRecall recall = later.service.recallWithEvents("u1", request(""));
        assertThat(recall.forgottenOrDecayed()).hasSize(1);
        assertThat(later.service.export("u1").confirmedPreferences()).singleElement()
                .satisfies(item -> assertThat(item.confidence()).isEqualTo(0.8d));
        PromptContext prompt = new ContextAssembler(6000).assemble(
                new PlanGenerationInput(request(""), 1, null, List.of()), recall.profile());
        assertThat(prompt.userMessage()).contains("### SECTION:PROFILE", "喜欢安静");
    }

    @Test
    void oppositeNumericRevisionImmediatelyForgetsConfirmedPreference() {
        Fixture fixture = fixture(Instant.parse("2026-01-01T00:00:00Z"));
        PreferenceCandidate candidate = null;
        for (int index = 1; index <= 3; index++) {
            PreferenceLearningResult result = fixture.service.recordAcceptedRevision("u1", "s" + index,
                    budgetDiff("3000", "5000"), request(""));
            if (!result.candidates().isEmpty()) candidate = result.candidates().get(0);
        }
        fixture.service.confirm("u1", candidate.id(), true);

        PreferenceLearningResult opposite = fixture.service.recordAcceptedRevision("u1", "s4",
                budgetDiff("5000", "3500"), request(""));
        assertThat(opposite.forgotten()).hasSize(1);
        assertThat(fixture.service.export("u1").confirmedPreferences()).isEmpty();
        assertThat(fixture.service.export("u1").auditLog())
                .anySatisfy(entry -> assertThat(entry.reason()).contains("相反修改"));
    }

    private PreferenceCandidate observeThree(PreferenceService service, String userId, String value) {
        PreferenceCandidate candidate = null;
        for (int index = 1; index <= 3; index++) {
            PreferenceLearningResult result = service.recordAcceptedRevision(userId, "s" + index,
                    preferenceDiff("普通", value), request(value));
            if (!result.candidates().isEmpty()) candidate = result.candidates().get(0);
        }
        return candidate;
    }

    private PlanningRequestDiff preferenceDiff(String before, String after) {
        return new PlanningRequestDiff(Map.of("preferences", new PlanningRequestDiff.Change(before, after)));
    }

    private PlanningRequestDiff budgetDiff(String before, String after) {
        return new PlanningRequestDiff(Map.of("budget", new PlanningRequestDiff.Change(
                new BigDecimal(before), new BigDecimal(after))));
    }

    private PlanRequest request(String preferences) {
        return new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
                new BigDecimal("5000"), preferences, new BigDecimal("600"), 3, List.of());
    }

    private Fixture fixture(Instant now) {
        PreferenceProperties properties = new PreferenceProperties();
        properties.setDirectory(directory.toString());
        properties.setMinSessions(3);
        properties.setDecayAfter(java.time.Duration.ofDays(90));
        properties.setDecayFactor(0.8d);
        properties.setDeleteThreshold(0.35d);
        UserProfileFileRepository repository = new UserProfileFileRepository(
                new ObjectMapper().findAndRegisterModules(), properties);
        Clock clock = Clock.fixed(now, ZoneOffset.UTC);
        return new Fixture(new PreferenceService(repository, new PromotionPolicy(properties), properties, clock));
    }

    private record Fixture(PreferenceService service) { }
}
