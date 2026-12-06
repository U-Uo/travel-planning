package com.looptrip;

final class UnsupportedPlanningSnapshotVersionException extends RuntimeException {
    private final int schemaVersion;

    UnsupportedPlanningSnapshotVersionException(int schemaVersion) {
        super("不支持的规划快照 schemaVersion=" + schemaVersion);
        this.schemaVersion = schemaVersion;
    }

    int schemaVersion() { return schemaVersion; }
}
