package com.looptrip;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

@Component
public final class PromotionPolicy {
    private final PreferenceProperties properties;

    public PromotionPolicy(PreferenceProperties properties) {
        this.properties = properties;
    }

    public PromotionDecision evaluate(List<RevisionRecord> records) {
        long sessions = records.stream().map(RevisionRecord::sessionId).distinct().count();
        if (sessions < properties.getMinSessions()) {
            return new PromotionDecision(PreferencePromotionState.WAIT,
                    "还需要 " + (properties.getMinSessions() - sessions) + " 个不同会话的观察");
        }
        Set<String> directions = records.stream().map(RevisionRecord::direction)
                .filter(value -> value != null && !value.isBlank() && !"ADD".equals(value))
                .collect(Collectors.toSet());
        if (directions.size() > 1) {
            return new PromotionDecision(PreferencePromotionState.REJECT, "修改方向来回变化，不能形成稳定偏好");
        }
        Set<String> conditions = records.stream().map(RevisionRecord::condition)
                .map(value -> value == null ? "" : value.strip()).collect(Collectors.toSet());
        if (conditions.size() > 1) {
            return new PromotionDecision(PreferencePromotionState.REJECT, "适用条件不稳定，不能形成可靠偏好");
        }
        boolean conditional = conditions.stream().anyMatch(value -> !value.isBlank());
        return conditional
                ? new PromotionDecision(PreferencePromotionState.CONDITIONAL_CONFIRM_REQUIRED,
                        "已在相同使用条件下跨会话稳定出现，请用户确认")
                : new PromotionDecision(PreferencePromotionState.CONFIRM_REQUIRED,
                        "已跨会话稳定出现，请用户确认");
    }
}
