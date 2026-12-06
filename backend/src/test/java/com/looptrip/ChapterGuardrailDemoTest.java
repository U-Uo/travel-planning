package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * 课堂演示专用：展示护栏效果，不代表生产 Loop 的最终设计。
 * 不加载 Spring，不调用 TravelPlanningEngine，也不调用模型。
 */
class ChapterGuardrailDemoTest {

    @Test
    void classroomDemo() {
        demonstrateChangingEvidenceMeansProgress();
        demonstrateScenarioAStopsForNoProgressWithHighestPriority();
        demonstrateScenarioBStopsBeforeRoundFourForTokenBudget();
        demonstrateTotalTimeGuard();
        demonstrateRoundLimitFallback();
    }

    private void demonstrateChangingEvidenceMeansProgress() {
        System.out.println("\n=== 热身：证据数字变化算有进展 ===");
        DemoLedger ledger = new DemoLedger();
        ledger.record(1, 1000, 1000, hard("C1", "超预算 1205 元"));
        ledger.record(2, 1000, 1000, hard("C1", "超预算 320 元"));
        GuardDecision decision = guards().beforeNextRound(ledger.snapshot(20_000, 60_000, 5));
        printDecision(3, decision);
        assertThat(decision.canContinue()).isTrue();
    }

    private void demonstrateScenarioAStopsForNoProgressWithHighestPriority() {
        System.out.println("\n=== 场景 A：C6 连续不变，第 3 轮前停止 ===");
        DemoLedger ledger = new DemoLedger();
        ledger.record(1, 3200, 4000, hard("C6", "必去景点缺失：灵隐寺"));
        printEstimate(ledger.snapshot(10_000, 12_000, 2), 2);
        ledger.record(2, 3200, 4000, hard("C6", "必去景点缺失：灵隐寺"));
        DemoSnapshot snapshot = ledger.snapshot(10_000, 12_000, 2);
        printEstimate(snapshot, 3);
        GuardDecision decision = guards().beforeNextRound(snapshot);
        printDecision(3, decision);
        assertThat(decision.code()).isEqualTo("G1_NO_PROGRESS");
        assertThat(decision.evidence()).contains("C6|必去景点缺失：灵隐寺");
    }

    private void demonstrateScenarioBStopsBeforeRoundFourForTokenBudget() {
        System.out.println("\n=== 场景 B：超支递减，但 Token 预算不足 ===");
        DemoLedger ledger = new DemoLedger();
        ledger.record(1, 4500, 1800, hard("C1", "超预算 1205 元"));
        ledger.record(2, 5200, 1900, hard("C1", "超预算 700 元"));
        ledger.record(3, 6100, 2000, hard("C1", "超预算 320 元"));
        DemoSnapshot snapshot = ledger.snapshot(20_000, 60_000, 8);
        printEstimate(snapshot, 4);
        GuardDecision decision = guards().beforeNextRound(snapshot);
        printDecision(4, decision);
        assertThat(snapshot.usedTokens()).isEqualTo(15_800);
        assertThat(snapshot.estimatedNextTokens()).isEqualTo(7_320);
        assertThat(decision.code()).isEqualTo("G2_TOKEN_BUDGET");
    }

    private void demonstrateTotalTimeGuard() {
        System.out.println("\n=== 场景 C：总时限护栏 ===");
        DemoLedger ledger = new DemoLedger();
        ledger.record(1, 500, 4000, hard("C1", "超预算 500 元"));
        ledger.record(2, 500, 5000, hard("C1", "超预算 300 元"));
        DemoSnapshot snapshot = ledger.snapshot(20_000, 14_000, 8);
        printEstimate(snapshot, 3);
        GuardDecision decision = guards().beforeNextRound(snapshot);
        printDecision(3, decision);
        assertThat(decision.code()).isEqualTo("G3_TOTAL_TIME");
    }

    private void demonstrateRoundLimitFallback() {
        System.out.println("\n=== 场景 D：轮次上限兜底 ===");
        DemoLedger ledger = new DemoLedger();
        ledger.record(1, 500, 500, hard("C1", "超预算 500 元"));
        ledger.record(2, 500, 500, hard("C1", "超预算 300 元"));
        DemoSnapshot snapshot = ledger.snapshot(20_000, 60_000, 2);
        printEstimate(snapshot, 3);
        GuardDecision decision = guards().beforeNextRound(snapshot);
        printDecision(3, decision);
        assertThat(decision.code()).isEqualTo("G4_MAX_ROUNDS");
    }

    private GuardChain guards() {
        return new GuardChain(List.of(new NoProgressGuard(), new TokenBudgetGuard(),
                new TotalTimeGuard(), new RoundLimitGuard()));
    }

    private HardProblem hard(String code, String evidence) {
        return new HardProblem(code, List.of(evidence));
    }

    private void printEstimate(DemoSnapshot snapshot, int nextRound) {
        System.out.printf("[第 %d 轮前] Token：已用 %d + 预估 %d；耗时：已用 %dms + 预估 %dms%n",
                nextRound, snapshot.usedTokens(), snapshot.estimatedNextTokens(),
                snapshot.usedMillis(), snapshot.estimatedNextMillis());
    }

    private void printDecision(int nextRound, GuardDecision decision) {
        if (decision.canContinue()) {
            System.out.printf("[第 %d 轮前] ALLOW：%s%n", nextRound, decision.reason());
        } else {
            System.out.printf("[第 %d 轮前] STOP %s%n原因：%s%n证据：%s%n建议：%s%n",
                    nextRound, decision.code(), decision.reason(), decision.evidence(), decision.advice());
        }
    }

    private record HardProblem(String ruleCode, List<String> evidence) {
        String fingerprintPart() {
            return ruleCode + "|" + evidence.stream().sorted().reduce((left, right) -> left + "|" + right).orElse("");
        }
    }

    private record RoundEntry(int round, long tokens, long elapsedMillis, List<HardProblem> unresolvedHardProblems) {
        String hardFingerprint() {
            return unresolvedHardProblems.stream().map(HardProblem::fingerprintPart).sorted().reduce((a, b) -> a + "||" + b).orElse("");
        }
    }

    private static final class DemoLedger {
        private final List<RoundEntry> entries = new ArrayList<>();

        void record(int round, long tokens, long elapsedMillis, HardProblem... problems) {
            RoundEntry entry = new RoundEntry(round, tokens, elapsedMillis, List.of(problems));
            entries.add(entry);
            System.out.printf("[记账] 第 %d 轮 Token=%d，耗时=%dms，未解决 HARD=%s%n",
                    round, tokens, elapsedMillis, entry.hardFingerprint());
        }

        DemoSnapshot snapshot(long tokenLimit, long timeLimitMillis, int maxRounds) {
            return new DemoSnapshot(List.copyOf(entries), tokenLimit, timeLimitMillis, maxRounds);
        }
    }

    private record DemoSnapshot(List<RoundEntry> rounds, long tokenLimit, long timeLimitMillis, int maxRounds) {
        long usedTokens() { return rounds.stream().mapToLong(RoundEntry::tokens).sum(); }
        long usedMillis() { return rounds.stream().mapToLong(RoundEntry::elapsedMillis).sum(); }
        long estimatedNextTokens() { return rounds.isEmpty() ? 0 : ceilTwentyPercent(rounds.get(rounds.size() - 1).tokens()); }
        long estimatedNextMillis() { return rounds.isEmpty() ? 0 : ceilTwentyPercent(rounds.get(rounds.size() - 1).elapsedMillis()); }
        private long ceilTwentyPercent(long value) { return (value * 12 + 9) / 10; }
    }

    private interface DemoGuard {
        GuardDecision evaluate(DemoSnapshot snapshot);
    }

    private record GuardDecision(boolean canContinue, String code, String reason, String evidence, String advice) {
        static GuardDecision allow(String reason) { return new GuardDecision(true, "ALLOW", reason, "", ""); }
        static GuardDecision stop(String code, String reason, String evidence, String advice) {
            return new GuardDecision(false, code, reason, evidence, advice);
        }
    }

    private record GuardChain(List<DemoGuard> guards) {
        GuardDecision beforeNextRound(DemoSnapshot snapshot) {
            if (snapshot.rounds().isEmpty()) return GuardDecision.allow("首轮直接放行");
            return guards.stream().map(guard -> guard.evaluate(snapshot)).filter(decision -> !decision.canContinue())
                    .findFirst().orElseGet(() -> GuardDecision.allow("所有护栏允许继续"));
        }
    }

    private static final class NoProgressGuard implements DemoGuard {
        @Override public GuardDecision evaluate(DemoSnapshot snapshot) {
            if (snapshot.rounds().size() < 2) return GuardDecision.allow("不足两轮，无法判断无进展");
            List<RoundEntry> rounds = snapshot.rounds();
            String previous = rounds.get(rounds.size() - 2).hardFingerprint();
            String latest = rounds.get(rounds.size() - 1).hardFingerprint();
            if (!latest.isEmpty() && latest.equals(previous)) {
                return GuardDecision.stop("G1_NO_PROGRESS", "连续两轮未解决 HARD 指纹一字不差",
                        latest, "请调整约束或人工修改方案，避免继续重复生成相同结果");
            }
            return GuardDecision.allow("HARD 指纹发生变化，仍有进展");
        }
    }

    private static final class TokenBudgetGuard implements DemoGuard {
        @Override public GuardDecision evaluate(DemoSnapshot snapshot) {
            long projected = snapshot.usedTokens() + snapshot.estimatedNextTokens();
            if (projected > snapshot.tokenLimit()) {
                return GuardDecision.stop("G2_TOKEN_BUDGET", "启动下一轮将超过 Token 预算",
                        snapshot.usedTokens() + "+" + snapshot.estimatedNextTokens() + "=" + projected
                                + " > " + snapshot.tokenLimit(), "提高 Token 上限、减少输入长度或接受当前最好版本");
            }
            return GuardDecision.allow("Token 预算充足");
        }
    }

    private static final class TotalTimeGuard implements DemoGuard {
        @Override public GuardDecision evaluate(DemoSnapshot snapshot) {
            long projected = snapshot.usedMillis() + snapshot.estimatedNextMillis();
            if (projected > snapshot.timeLimitMillis()) {
                return GuardDecision.stop("G3_TOTAL_TIME", "启动下一轮将超过总时限",
                        snapshot.usedMillis() + "+" + snapshot.estimatedNextMillis() + "=" + projected
                                + "ms > " + snapshot.timeLimitMillis() + "ms", "提高总时限或接受当前最好版本");
            }
            return GuardDecision.allow("总时限充足");
        }
    }

    private static final class RoundLimitGuard implements DemoGuard {
        @Override public GuardDecision evaluate(DemoSnapshot snapshot) {
            if (snapshot.rounds().size() >= snapshot.maxRounds()) {
                return GuardDecision.stop("G4_MAX_ROUNDS", "已达到最大轮次",
                        "已完成 " + snapshot.rounds().size() + " 轮，最大允许 " + snapshot.maxRounds() + " 轮",
                        "接受当前最好版本，或明确提高最大轮次后重新运行");
            }
            return GuardDecision.allow("尚未达到轮次上限");
        }
    }
}
