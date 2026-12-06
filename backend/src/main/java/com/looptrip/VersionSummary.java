package com.looptrip;

public record VersionSummary(int version, TerminalState terminalState, int rounds,
                             long estimatedTokens, int problemsCount, String answer) {
    static VersionSummary from(PlanningVersion version) {
        if (version == null) return null;
        PlanningResult result = version.result();
        return new VersionSummary(version.version(), version.terminalState(), version.rounds(),
                version.estimatedTokens(), result == null ? 0 : result.problems().size(),
                result == null ? "" : result.answer());
    }
}
