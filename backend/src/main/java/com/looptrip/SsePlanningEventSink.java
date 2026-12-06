package com.looptrip;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

public final class SsePlanningEventSink implements EventSink {
    private static final Logger log = LoggerFactory.getLogger(SsePlanningEventSink.class);

    private final PlanningSession session;
    private final PlanningEventSanitizer sanitizer;
    private final ScheduledExecutorService scheduler;
    private final long heartbeatMillis;
    private final Supplier<SseEmitter> emitterFactory;
    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();
    private final java.util.Map<SseEmitter, ScheduledFuture<?>> heartbeats = new ConcurrentHashMap<>();
    private volatile long lastEventAt = System.currentTimeMillis();

    SsePlanningEventSink(PlanningSession session, PlanningEventSanitizer sanitizer,
                         ScheduledExecutorService scheduler, long heartbeatMillis) {
        this(session, sanitizer, scheduler, heartbeatMillis, () -> new SseEmitter(0L));
    }

    SsePlanningEventSink(PlanningSession session, PlanningEventSanitizer sanitizer,
                         ScheduledExecutorService scheduler, long heartbeatMillis,
                         Supplier<SseEmitter> emitterFactory) {
        this.session = session;
        this.sanitizer = sanitizer;
        this.scheduler = scheduler;
        this.heartbeatMillis = heartbeatMillis;
        this.emitterFactory = emitterFactory;
    }

    @Override
    public void emit(PlanningEvent event) {
        // 引擎内的结束事件会先于会话结果落库；由会话服务在结果可读后统一发布。
        if (event.type() == PlanningEventType.PLANNING_FINISHED) return;
        PlanningStreamEvent safeEvent = sanitizer.sanitize(event);
        session.addEvent(safeEvent);
        lastEventAt = System.currentTimeMillis();
        broadcast(safeEvent);
    }

    void publishTerminal(int round, String message) {
        PlanningStreamEvent event = new PlanningStreamEvent(round, PlanningEventType.PLANNING_FINISHED,
                message, null, null, null, null);
        session.addEvent(event);
        broadcast(event);
    }

    SseEmitter subscribe() {
        SseEmitter emitter = emitterFactory.get();
        emitters.add(emitter);
        Runnable cleanup = () -> remove(emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ignored -> cleanup.run());
        heartbeats.put(emitter, scheduler.scheduleWithFixedDelay(() -> sendHeartbeatIfIdle(emitter),
                heartbeatMillis, heartbeatMillis, TimeUnit.MILLISECONDS));
        // 立即提交 SSE 响应，让浏览器进入 OPEN 状态并主动读取会话快照。
        send(emitter, heartbeat());
        return emitter;
    }

    void complete() {
        for (SseEmitter emitter : emitters) {
            try { emitter.complete(); } catch (RuntimeException ignored) { }
            remove(emitter);
        }
        emitters.clear();
    }

    private void sendHeartbeatIfIdle(SseEmitter emitter) {
        if (System.currentTimeMillis() - lastEventAt < heartbeatMillis) return;
        send(emitter, heartbeat());
    }

    private PlanningStreamEvent heartbeat() {
        return new PlanningStreamEvent(0, PlanningEventType.HEARTBEAT,
                "连接正常", null, null, null, null);
    }

    private void broadcast(PlanningStreamEvent event) {
        for (SseEmitter emitter : emitters) send(emitter, event);
    }

    private void send(SseEmitter emitter, PlanningStreamEvent event) {
        try {
            emitter.send(SseEmitter.event().data(event));
        } catch (IOException | RuntimeException exception) {
            remove(emitter);
            try { emitter.complete(); } catch (RuntimeException ignored) { }
            log.debug("SSE subscriber removed sessionId={}", session.id());
        }
    }

    private void remove(SseEmitter emitter) {
        emitters.remove(emitter);
        ScheduledFuture<?> future = heartbeats.remove(emitter);
        if (future != null) future.cancel(false);
    }
}
