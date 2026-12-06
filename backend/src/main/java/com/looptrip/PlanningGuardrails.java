package com.looptrip;

import java.math.RoundingMode;

import org.springframework.stereotype.Component;

@Component
public class PlanningGuardrails {
    private final PlanningProperties properties;

    public PlanningGuardrails(PlanningProperties properties) { this.properties = properties; }

    public GuardrailDecision beforeRound(PlanningLedgerSnapshot snapshot, int requestMaxRounds) {
        if (snapshot.rounds().isEmpty()) return GuardrailDecision.allow();

        int sameLimit = properties.getSameFingerprintLimit();
        if (sameLimit > 0 && snapshot.rounds().size() >= sameLimit) {
            var tail = snapshot.rounds().subList(snapshot.rounds().size() - sameLimit, snapshot.rounds().size());
            String fingerprint = tail.get(0).unresolvedHardFingerprint();
            boolean unchanged = !fingerprint.isBlank()
                    && tail.stream().allMatch(entry -> entry.unresolvedHardFingerprint().equals(fingerprint));
            if (unchanged) return stop("G1_NO_PROGRESS", "连续 " + sameLimit + " 轮 HARD 失败指纹一字不差",
                    fingerprint, "请调整约束或人工修改方案，避免继续生成相同结果");
        }

        long estimatedNextTokens = multiplyCeiling(snapshot.latest().estimatedTokens());
        long projectedTokens = snapshot.usedEstimatedTokens() + estimatedNextTokens;
        if (projectedTokens > properties.getMaxTokens()) {
            return stop("G2_TOKEN_BUDGET", "启动下一轮将超过估算 Token 预算",
                    snapshot.usedEstimatedTokens() + "+" + estimatedNextTokens + "=" + projectedTokens
                            + " > " + properties.getMaxTokens(), "提高 Token 上限、缩短输入或接受当前最好版本");
        }

        long estimatedNextMillis = multiplyCeiling(snapshot.latest().elapsedMillis());
        long maxMillis = properties.getMaxDuration().toMillis();
        long projectedMillis = snapshot.usedMillis() + estimatedNextMillis;
        if (projectedMillis > maxMillis) {
            return stop("G3_TOTAL_TIME", "启动下一轮将超过总时限",
                    snapshot.usedMillis() + "+" + estimatedNextMillis + "=" + projectedMillis + "ms > " + maxMillis + "ms",
                    "提高总时限或接受当前最好版本");
        }

        if (snapshot.rounds().size() >= requestMaxRounds) {
            return stop("G4_MAX_ROUNDS", "已达到最大轮次",
                    "已完成 " + snapshot.rounds().size() + " 轮，最大允许 " + requestMaxRounds + " 轮",
                    "接受当前最好版本，或提高最大轮次后重新规划");
        }
        return GuardrailDecision.allow();
    }

    private long multiplyCeiling(long value) {
        return properties.getMultiplier().multiply(java.math.BigDecimal.valueOf(value))
                .setScale(0, RoundingMode.CEILING).longValueExact();
    }

    private GuardrailDecision stop(String code, String reason, String evidence, String suggestion) {
        return GuardrailDecision.stop(new StopReport(code, reason, evidence, suggestion));
    }
}
