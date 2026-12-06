package com.looptrip;

import java.util.List;

public record RollbackPlanningResponse(String sessionId, boolean accepted, String reason, String suggestion,
                                       Integer activeVersion, List<Integer> availableVersions,
                                       VersionSummary selectedVersion) {
}
