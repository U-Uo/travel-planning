package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

class TravelPlanningEngineArchitectureTests {
    @Test
    void engineDoesNotDependOnSessionTypesAndSeedIsPureData() throws Exception {
        java.util.Set<String> forbidden = java.util.Set.of(
                "ContextAssembler", "PromptDumper", "UserProfile", "PreferenceService",
                "UserProfileFileRepository", "PromotionPolicy");
        String engineSource = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/com/looptrip/TravelPlanningEngine.java"));
        assertThat(engineSource).doesNotContain("ContextAssembler", "PromptDumper", "UserProfile",
                "PreferenceService", "UserProfileFileRepository", "PromotionPolicy");
        assertThat(Arrays.stream(TravelPlanningEngine.class.getDeclaredFields())
                .map(field -> field.getType().getSimpleName()))
                .noneMatch(name -> name.contains("Session") || forbidden.contains(name));
        assertThat(Arrays.stream(TravelPlanningEngine.class.getDeclaredConstructors())
                .flatMap(constructor -> Arrays.stream(constructor.getParameterTypes()))
                .map(Class::getSimpleName))
                .noneMatch(name -> name.contains("Session") || forbidden.contains(name));
        assertThat(Arrays.stream(PlanningSeed.class.getRecordComponents()).map(component -> component.getType().getName()))
                .containsExactly(TripPlan.class.getName(), java.util.List.class.getName());
    }
}
