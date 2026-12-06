package com.looptrip;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.looptrip.graph.GraphState;

record PlanningGraphState(
        PlanRequest request,
        PlanningSeed seed,
        CollectingEventSink historySink,
        EventSink eventSink,
        List<RoundSnapshot> snapshots,
        PlanningLedger ledger,
        RoundSnapshot previousRound,
        RoundSnapshot bestRound,
        boolean acceptedCandidate,
        PlanGenerationInput generationInput,
        GeneratedPlan generatedPlan,
        Instant roundStartedAt,
        PlanningFacts facts,
        PlanningUserIntent userIntent,
        int userRevisionCount,
        List<String> userFeedback,
        PlanningGraphSignal signal,
        PlanningResult result) implements GraphState {

    PlanningGraphState {
        snapshots = List.copyOf(snapshots);
        userIntent = userIntent == null ? PlanningUserIntent.none() : userIntent;
        userFeedback = userFeedback == null ? List.of() : List.copyOf(userFeedback);
    }

    static PlanningGraphState initial(PlanRequest request, PlanningSeed seed,
                                      CollectingEventSink historySink, EventSink eventSink) {
        return new PlanningGraphState(request, seed, historySink, eventSink, List.of(), new PlanningLedger(),
                null, null, false, null, null, null, PlanningFacts.absent(), PlanningUserIntent.none(),
                0, List.of(), PlanningGraphSignal.INITIAL, null);
    }

    static PlanningGraphState restore(PlanningGraphCheckpointState checkpoint,
                                      CollectingEventSink historySink, EventSink eventSink) {
        List<RoundSnapshot> snapshots = checkpoint.snapshots();
        RoundSnapshot previous = snapshots.isEmpty() ? null : snapshots.get(snapshots.size() - 1);
        RoundSnapshot best = checkpoint.bestRound() == null ? null : snapshots.stream()
                .filter(round -> round.round() == checkpoint.bestRound()).findFirst().orElse(null);
        return new PlanningGraphState(checkpoint.request(), checkpoint.seed(), historySink, eventSink,
                snapshots, PlanningLedger.from(checkpoint.ledgerEntries()), previous, best,
                checkpoint.acceptedCandidate(), null, null, null, checkpoint.facts(),
                PlanningUserIntent.none(), checkpoint.userRevisionCount(), checkpoint.userFeedback(),
                PlanningGraphSignal.AWAITING_USER, checkpoint.result());
    }

    PlanningGraphState withUserIntent(PlanningUserIntent intent) {
        return new PlanningGraphState(request, seed, historySink, eventSink, snapshots, ledger,
                previousRound, bestRound, acceptedCandidate, generationInput, generatedPlan, roundStartedAt,
                facts, intent, userRevisionCount, userFeedback, signal, result);
    }

    PlanningGraphCheckpointState checkpoint() {
        return new PlanningGraphCheckpointState(request, seed, snapshots, ledger.snapshot().rounds(),
                bestRound == null ? null : bestRound.round(), acceptedCandidate, facts,
                userRevisionCount, userFeedback, result);
    }

    PlanningGraphState merge(PlanningStateDelta delta) {
        List<RoundSnapshot> updatedSnapshots = snapshots;
        RoundSnapshot updatedPrevious = previousRound;
        if (delta.appendedRound() != null) {
            updatedSnapshots = new ArrayList<>(snapshots);
            updatedSnapshots.add(delta.appendedRound());
            updatedPrevious = delta.appendedRound();
        }
        PlanningLedger updatedLedger = delta.ledgerEntry() == null
                ? ledger : ledger.recordAfterRound(delta.ledgerEntry());
        PlanningFacts updatedFacts = delta.factSourceUpdate() == null
                ? facts : facts.with(delta.factSourceUpdate());
        List<String> updatedFeedback = delta.replaceUserFeedback()
                ? (delta.userFeedback() == null ? List.of() : delta.userFeedback()) : userFeedback;
        return new PlanningGraphState(
                delta.revisedRequest() == null ? request : delta.revisedRequest(),
                seed, historySink, eventSink, updatedSnapshots, updatedLedger, updatedPrevious,
                delta.bestRound() == null ? bestRound : delta.bestRound(),
                delta.acceptedCandidate() == null ? acceptedCandidate : delta.acceptedCandidate(),
                delta.generationInput() == null ? generationInput : delta.generationInput(),
                delta.generatedPlan() == null ? generatedPlan : delta.generatedPlan(),
                delta.roundStartedAt() == null ? roundStartedAt : delta.roundStartedAt(),
                updatedFacts,
                delta.userIntent() == null ? userIntent : delta.userIntent(),
                delta.userRevisionCount() == null ? userRevisionCount : delta.userRevisionCount(),
                updatedFeedback,
                delta.signal(),
                delta.result() == null ? result : delta.result());
    }
}