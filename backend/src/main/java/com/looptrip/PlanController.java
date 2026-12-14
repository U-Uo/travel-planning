package com.looptrip;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/plan")
public class PlanController {

    private final PlanningSessionService sessions;

    public PlanController(PlanningSessionService sessions) {
        this.sessions = sessions;
    }

    @PostMapping("/ask")
    public ResponseEntity<StartPlanningResponse> ask(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestBody(required = false) PlanRequest request) {
        String sessionId = userId == null ? sessions.start(request) : sessions.start(request, userId);
        return ResponseEntity.accepted().body(new StartPlanningResponse(sessionId));
    }

    ResponseEntity<StartPlanningResponse> ask(PlanRequest request) {
        return ask("course-demo-user", request);
    }

    @GetMapping(value = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@PathVariable String id, HttpServletResponse response) {
        response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
        return sessions.subscribe(id);
    }

    @GetMapping("/{id}")
    public PlanningSessionSnapshot snapshot(@PathVariable String id) {
        return sessions.snapshot(id);
    }

    @PostMapping("/{id}/cancel")
    public CancelPlanningResponse cancel(@PathVariable String id) {
        return sessions.cancel(id);
    }

    @PostMapping("/{id}/revisions")
    public RevisionPlanningResponse revise(@PathVariable String id,
                                           @RequestBody(required = false) RevisionRequest request) {
        return sessions.revise(id, request);
    }

    @PostMapping("/{id}/resume")
    public PlanningResumeResponse resume(@PathVariable String id,
                                         @RequestBody(required = false) PlanningResumeRequest request) {
        return sessions.resume(id, request);
    }

    @PostMapping("/{id}/rollback")
    public RollbackPlanningResponse rollback(@PathVariable String id, @RequestParam int version) {
        return sessions.rollback(id, version);
    }

    @PostMapping("/{id}/chat")
    public PlanningChatResponse chat(@PathVariable String id,
                                     @RequestBody(required = false) PlanningChatRequest request) {
        return sessions.chat(id, request);
    }

    @PostMapping("/{id}/preferences/{candidateId}/confirmation")
    public PreferenceConfirmationResult confirmPreference(@PathVariable String id,
                                                           @PathVariable String candidateId,
                                                           @RequestBody PreferenceConfirmationRequest request) {
        return sessions.confirmPreference(id, candidateId, request != null && request.remember());
    }

    @GetMapping("/profile")
    public UserPreferenceData exportProfile(
            @RequestHeader(value = "X-User-Id", defaultValue = "course-demo-user") String userId) {
        return sessions.exportProfile(userId);
    }

    @DeleteMapping("/{id}/preferences/{preferenceId}")
    public java.util.Map<String, Object> deletePreference(
            @PathVariable String id,
            @PathVariable String preferenceId,
            @RequestHeader(value = "X-User-Id", defaultValue = "course-demo-user") String userId) {
        return java.util.Map.of("deleted", sessions.deletePreference(id, preferenceId, userId));
    }

    @DeleteMapping("/{id}/profile")
    public java.util.Map<String, Object> clearProfile(
            @PathVariable String id,
            @RequestHeader(value = "X-User-Id", defaultValue = "course-demo-user") String userId) {
        sessions.clearProfile(id, userId);
        return java.util.Map.of("cleared", true);
    }

    @PutMapping("/profile/learning")
    public UserPreferenceData setLearning(
            @RequestHeader(value = "X-User-Id", defaultValue = "course-demo-user") String userId,
            @RequestBody PreferenceLearningToggleRequest request) {
        return sessions.setLearningEnabled(userId, request != null && request.enabled());
    }
}
