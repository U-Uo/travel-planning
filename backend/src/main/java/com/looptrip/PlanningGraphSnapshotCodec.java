package com.looptrip;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

@Component
final class PlanningGraphSnapshotCodec {
    private final ObjectMapper objectMapper;

    PlanningGraphSnapshotCodec(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper.copy().findAndRegisterModules();
    }

    PlanningGraphSnapshot encode(String currentNode, PlanningGraphCheckpointState state) {
        return new PlanningGraphSnapshot(PlanningGraphSnapshot.CURRENT_SCHEMA_VERSION, currentNode,
                objectMapper.valueToTree(state));
    }

    DecodedPlanningGraphSnapshot decode(PlanningGraphSnapshot snapshot) {
        if (snapshot == null) return null;
        if (snapshot.schemaVersion() != PlanningGraphSnapshot.CURRENT_SCHEMA_VERSION) {
            throw new UnsupportedPlanningSnapshotVersionException(snapshot.schemaVersion());
        }
        try {
            PlanningGraphCheckpointState state = objectMapper.treeToValue(
                    snapshot.graphState(), PlanningGraphCheckpointState.class);
            return new DecodedPlanningGraphSnapshot(snapshot.currentNode(), state);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("规划快照无法解析", exception);
        }
    }
}

record DecodedPlanningGraphSnapshot(String currentNode, PlanningGraphCheckpointState state) { }
