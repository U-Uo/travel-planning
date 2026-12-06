package com.looptrip;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

final class PlanningSession {
    private final String id;
    private final String userId;
    private final Instant createdAt;
    private final CopyOnWriteArrayList<PlanningStreamEvent> events;
    private final List<PlanningVersion> versions;
    private final List<PlanningConversationTurn> conversationHistory;
    private volatile Instant updatedAt;
    private volatile PlanningSessionState state;
    private volatile TerminalState terminalState;
    private volatile PlanRequest currentRequest;
    private volatile PlanningResult result;
    private volatile ApiExceptionHandler.ApiError error;
    private volatile boolean cancellationRequested;
    private volatile int activeVersion;
    private volatile PlanningRequestDiff pendingDiff = new PlanningRequestDiff(java.util.Map.of());
    private volatile PlanningIntent pendingIntent;
    private volatile PlanningGraphSnapshot graphSnapshot;

    PlanningSession(String id) {
        this(id, "course-demo-user", Instant.now(), Instant.now(), PlanningSessionState.CREATED, null, null,
                List.of(), List.of(), 0, null, null, false);
    }

    PlanningSession(String id, PlanRequest request, Instant now) {
        this(id, "course-demo-user", now, now, PlanningSessionState.CREATED, null, request,
                List.of(), List.of(), 0, null, null, false);
    }

    PlanningSession(String id, String userId, PlanRequest request, Instant now) {
        this(id, userId, now, now, PlanningSessionState.CREATED, null, request,
                List.of(), List.of(), 0, null, null, false);
    }

    private PlanningSession(String id, String userId, Instant createdAt, Instant updatedAt,
                            PlanningSessionState state, TerminalState terminalState,
                            PlanRequest currentRequest, List<PlanningStreamEvent> events,
                            List<PlanningVersion> versions, int activeVersion, PlanningResult result,
                            ApiExceptionHandler.ApiError error, boolean cancellationRequested) {
        this(id, userId, createdAt, updatedAt, state, terminalState, currentRequest, events, versions,
                activeVersion, result, error, cancellationRequested, null, List.of());
    }

    private PlanningSession(String id, String userId, Instant createdAt, Instant updatedAt,
                            PlanningSessionState state, TerminalState terminalState,
                            PlanRequest currentRequest, List<PlanningStreamEvent> events,
                            List<PlanningVersion> versions, int activeVersion, PlanningResult result,
                            ApiExceptionHandler.ApiError error, boolean cancellationRequested,
                            PlanningIntent pendingIntent) {
        this(id, userId, createdAt, updatedAt, state, terminalState, currentRequest, events, versions,
                activeVersion, result, error, cancellationRequested, pendingIntent, List.of());
    }

    PlanningSession(String id, Instant createdAt, Instant updatedAt, PlanningSessionState state,
                    TerminalState terminalState, PlanRequest currentRequest,
                    List<PlanningStreamEvent> events, List<PlanningVersion> versions, int activeVersion,
                    PlanningResult result, ApiExceptionHandler.ApiError error, boolean cancellationRequested) {
        this(id, "course-demo-user", createdAt, updatedAt, state, terminalState, currentRequest, events, versions,
                activeVersion, result, error, cancellationRequested, null);
    }

    PlanningSession(String id, Instant createdAt, Instant updatedAt, PlanningSessionState state,
                    TerminalState terminalState, PlanRequest currentRequest,
                    List<PlanningStreamEvent> events, List<PlanningVersion> versions, int activeVersion,
                    PlanningResult result, ApiExceptionHandler.ApiError error, boolean cancellationRequested,
                    PlanningIntent pendingIntent) {
        this(id, "course-demo-user", createdAt, updatedAt, state, terminalState, currentRequest, events, versions,
                activeVersion, result, error, cancellationRequested, pendingIntent, List.of());
    }

    PlanningSession(String id, Instant createdAt, Instant updatedAt, PlanningSessionState state,
                    TerminalState terminalState, PlanRequest currentRequest,
                    List<PlanningStreamEvent> events, List<PlanningVersion> versions, int activeVersion,
                    PlanningResult result, ApiExceptionHandler.ApiError error, boolean cancellationRequested,
                    PlanningIntent pendingIntent, List<PlanningConversationTurn> conversationHistory) {
        this(id, "course-demo-user", createdAt, updatedAt, state, terminalState, currentRequest, events,
                versions, activeVersion, result, error, cancellationRequested, pendingIntent, conversationHistory);
    }

    PlanningSession(String id, String userId, Instant createdAt, Instant updatedAt, PlanningSessionState state,
                    TerminalState terminalState, PlanRequest currentRequest,
                    List<PlanningStreamEvent> events, List<PlanningVersion> versions, int activeVersion,
                    PlanningResult result, ApiExceptionHandler.ApiError error, boolean cancellationRequested,
                    PlanningIntent pendingIntent, List<PlanningConversationTurn> conversationHistory) {
        this(id, userId, createdAt, updatedAt, state, terminalState, currentRequest, events, versions,
                activeVersion, result, error, cancellationRequested, pendingIntent, conversationHistory, null);
    }

    PlanningSession(String id, String userId, Instant createdAt, Instant updatedAt, PlanningSessionState state,
                    TerminalState terminalState, PlanRequest currentRequest,
                    List<PlanningStreamEvent> events, List<PlanningVersion> versions, int activeVersion,
                    PlanningResult result, ApiExceptionHandler.ApiError error, boolean cancellationRequested,
                    PlanningIntent pendingIntent, List<PlanningConversationTurn> conversationHistory,
                    PlanningGraphSnapshot graphSnapshot) {
        this.id = id;
        this.userId = UserProfileFileRepository.normalizeUserId(userId);
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.state = state;
        this.terminalState = terminalState;
        this.currentRequest = currentRequest;
        this.events = new CopyOnWriteArrayList<>(events == null ? List.of() : events);
        this.versions = new ArrayList<>(versions == null ? List.of() : versions);
        this.conversationHistory = new ArrayList<>(
                conversationHistory == null ? List.of() : conversationHistory);
        this.activeVersion = activeVersion;
        this.result = result;
        this.error = error;
        this.cancellationRequested = cancellationRequested;
        this.pendingIntent = pendingIntent;
        this.graphSnapshot = graphSnapshot;
    }

    String id() { return id; }
    String userId() { return userId; }
    Instant createdAt() { return createdAt; }
    Instant updatedAt() { return updatedAt; }
    PlanningSessionState state() { return state; }
    TerminalState terminalState() { return terminalState; }
    PlanRequest currentRequest() { return currentRequest; }
    boolean cancellationRequested() { return cancellationRequested; }
    List<PlanningStreamEvent> events() { return List.copyOf(events); }
    PlanningGraphSnapshot graphSnapshot() { return graphSnapshot; }

    synchronized void rememberPendingIntent(PlanningIntent intent) {
        pendingIntent = intent;
        touch();
    }

    synchronized PlanningIntent consumePendingIntent() {
        PlanningIntent value = pendingIntent;
        pendingIntent = null;
        touch();
        return value;
    }

    synchronized void addConversationTurn(PlanningConversationTurn turn) {
        conversationHistory.add(turn);
        touch();
    }

    synchronized void addEvent(PlanningStreamEvent event) {
        events.add(event);
        touch();
    }

    synchronized void running() {
        state = PlanningSessionState.RUNNING;
        error = null;
        touch();
    }

    synchronized void beginRevision(PlanRequest request, PlanningRequestDiff diff) {
        state = PlanningSessionState.REVISING;
        terminalState = null;
        currentRequest = request;
        pendingDiff = diff;
        cancellationRequested = false;
        error = null;
        touch();
    }

    synchronized void awaiting(PlanningResult value, PlanningGraphSnapshot snapshot) {
        result = value;
        graphSnapshot = snapshot;
        terminalState = null;
        state = PlanningSessionState.AWAITING_USER;
        error = null;
        cancellationRequested = false;
        touch();
    }

    synchronized void beginResume(PlanRequest request, PlanningRequestDiff diff) {
        state = PlanningSessionState.REVISING;
        terminalState = null;
        currentRequest = request;
        pendingDiff = diff == null ? new PlanningRequestDiff(java.util.Map.of()) : diff;
        cancellationRequested = false;
        error = null;
        touch();
    }

    synchronized PlanningVersion completed(PlanningResult value) {
        long tokens = value.roundSnapshots().stream().mapToLong(RoundSnapshot::estimatedTokens).sum();
        PlanningVersion version = new PlanningVersion(versions.size() + 1, pendingDiff,
                value.terminalState(), value.roundsUsed(), tokens, currentRequest, value);
        versions.add(version);
        activeVersion = version.version();
        result = value;
        terminalState = value.terminalState();
        state = PlanningSessionState.CLOSED;
        graphSnapshot = null;
        pendingDiff = new PlanningRequestDiff(java.util.Map.of());
        touch();
        return version;
    }

    synchronized void failed(String code, String message) {
        error = new ApiExceptionHandler.ApiError(code, message);
        state = PlanningSessionState.CLOSED;
        graphSnapshot = null;
        touch();
    }

    synchronized void requestCancellation() {
        cancellationRequested = true;
        touch();
    }

    synchronized PlanningVersion activePlanningVersion() {
        return versions.stream().filter(version -> version.version() == activeVersion).findFirst().orElse(null);
    }

    synchronized PlanningSeed seed() {
        PlanningVersion active = activePlanningVersion();
        if (active == null || active.result() == null) return PlanningSeed.empty();
        return new PlanningSeed(active.result().tripPlan(), active.result().problems());
    }

    synchronized List<Integer> availableVersions() {
        return versions.stream().map(PlanningVersion::version).toList();
    }

    synchronized PlanningVersion rollback(int version) {
        if (state != PlanningSessionState.CLOSED) return null;
        PlanningVersion selected = versions.stream().filter(item -> item.version() == version).findFirst().orElse(null);
        if (selected == null) return null;
        activeVersion = selected.version();
        currentRequest = selected.request();
        result = selected.result();
        terminalState = selected.terminalState();
        error = null;
        touch();
        return selected;
    }

    synchronized PlanningSessionSnapshot snapshot() {
        return new PlanningSessionSnapshot(id, state, terminalState, events(), result, error,
                activeVersion == 0 ? null : activeVersion,
                versions.stream().map(VersionSummary::from).toList(),
                List.copyOf(conversationHistory));
    }

    synchronized PlanningSessionPersistence persistence() {
        return new PlanningSessionPersistence(id, userId, createdAt, updatedAt, state, terminalState, currentRequest,
                events(), List.copyOf(versions), activeVersion, result, error, cancellationRequested,
                pendingIntent, List.copyOf(conversationHistory), graphSnapshot);
    }

    private void touch() { updatedAt = Instant.now(); }
}
