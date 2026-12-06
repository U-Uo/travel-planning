package com.looptrip;

import java.time.Instant;
import java.util.List;

import com.looptrip.graph.StateDelta;

record PlanningStateDelta(
        PlanningGraphSignal signal,
        PlanGenerationInput generationInput,
        GeneratedPlan generatedPlan,
        Instant roundStartedAt,
        RoundSnapshot appendedRound,
        PlanningRoundLedgerEntry ledgerEntry,
        RoundSnapshot bestRound,
        Boolean acceptedCandidate,
        PlanningResult result,
        FactSourceUpdate factSourceUpdate,
        PlanRequest revisedRequest,
        PlanningUserIntent userIntent,
        Integer userRevisionCount,
        List<String> userFeedback,
        boolean replaceUserFeedback) implements StateDelta {

    static PlanningStateDelta signal(PlanningGraphSignal signal) {
        return base(signal);
    }

    static PlanningStateDelta terminal(PlanningGraphSignal signal, PlanningResult result) {
        return new PlanningStateDelta(signal, null, null, null, null, null, null, null, result,
                null, null, null, null, null, false);
    }

    static PlanningStateDelta generated(PlanGenerationInput input, GeneratedPlan generated, Instant startedAt) {
        return new PlanningStateDelta(PlanningGraphSignal.GENERATED, input, generated, startedAt,
                null, null, null, null, null, null, null, null, null, List.of(), true);
    }

    static PlanningStateDelta validated(RoundSnapshot round, PlanningRoundLedgerEntry ledgerEntry,
                                        RoundSnapshot bestRound, boolean acceptedCandidate) {
        return new PlanningStateDelta(PlanningGraphSignal.VALIDATED, null, null, null,
                round, ledgerEntry, bestRound, acceptedCandidate, null, null,
                null, null, null, null, false);
    }

    static PlanningStateDelta fact(FactSource source, FactSourceResult<?> result) {
        return new PlanningStateDelta(PlanningGraphSignal.FACT_SOURCE_COMPLETED, null, null, null,
                null, null, null, null, null, new FactSourceUpdate(source, result),
                null, null, null, null, false);
    }

    static PlanningStateDelta awaiting(PlanningResult result) {
        return new PlanningStateDelta(PlanningGraphSignal.AWAITING_USER, null, null, null,
                null, null, null, null, result, null, null, PlanningUserIntent.none(),
                null, null, false);
    }

    static PlanningStateDelta revise(PlanningUserIntent intent, int revisionCount) {
        return new PlanningStateDelta(PlanningGraphSignal.USER_REVISION, null, null, null,
                null, null, null, false, null, null, intent.revisedRequest(), PlanningUserIntent.none(),
                revisionCount, intent.feedback(), true);
    }

    private static PlanningStateDelta base(PlanningGraphSignal signal) {
        return new PlanningStateDelta(signal, null, null, null, null, null, null, null, null,
                null, null, null, null, null, false);
    }
}