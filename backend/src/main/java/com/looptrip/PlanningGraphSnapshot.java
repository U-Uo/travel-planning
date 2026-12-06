package com.looptrip;

import com.fasterxml.jackson.databind.JsonNode;

record PlanningGraphSnapshot(int schemaVersion, String currentNode, JsonNode graphState) {
    static final int CURRENT_SCHEMA_VERSION = 1;
}
