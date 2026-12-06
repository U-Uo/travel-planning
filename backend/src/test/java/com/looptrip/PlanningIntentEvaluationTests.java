package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;

@EnabledIfSystemProperty(named = "looptrip.eval", matches = "true")
class PlanningIntentEvaluationTests {
    private static final String MODEL = "deepseek-flash";
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void evaluateIntentRecognitionAndWriteMarkdownReport() throws Exception {
        String apiKey = System.getenv("DEEPSEEK_API_KEY");
        assertThat(apiKey).as("DEEPSEEK_API_KEY must be set for explicit evaluation").isNotBlank();
        Path evalRoot = findEvalRoot();
        List<EvalCase> cases = readCases(evalRoot.resolve("intents.jsonl"));
        assertThat(cases).hasSize(50);

        OpenAiApi api = OpenAiApi.builder()
                .baseUrl("https://api.deepseek.com")
                .apiKey(apiKey).build();
        OpenAiChatOptions options = OpenAiChatOptions.builder().model(MODEL).temperature(0.2)
                .extraBody(Map.of("thinking", Map.of("type", "disabled"))).build();
        OpenAiChatModel model = OpenAiChatModel.builder().openAiApi(api).defaultOptions(options).build();
        ModelPlanningIntentRecognizer modelRecognizer =
                new ModelPlanningIntentRecognizer(ChatClient.builder(model));
        PlanningIntentRecognizer recognizer = new CascadingPlanningIntentRecognizer(modelRecognizer);
        PlanningIntentGate gate = new PlanningIntentGate();
        PlanRequest request = new PlanRequest("北京", "杭州", LocalDate.parse("2026-10-01"), 3,
                new BigDecimal("5000"), "文化", new BigDecimal("600"), 3, List.of());

        List<EvalResult> results = new ArrayList<>();
        for (EvalCase item : cases) {
            PlanningIntent actual = recognizer.recognize(item.utterance());
            PlanningIntentGateDecision decision = gate.decide(actual, request, 3, false);
            String actualExit = exit(actual.action(), decision.decision());
            results.add(new EvalResult(item, actual, actualExit,
                    actual.action().name().equals(item.action()), slotsMatch(item.slots(), actual.slots()),
                    actualExit.equals(item.expectedExit())));
        }

        Path reports = evalRoot.resolve("reports");
        Files.createDirectories(reports);
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path report = reports.resolve("intent-eval-" + timestamp + ".md");
        Files.writeString(report, report(results), StandardCharsets.UTF_8);
        System.out.println("INTENT_EVAL_REPORT=" + report.toAbsolutePath());
        System.out.println(summaryLine(results));
    }

    private List<EvalCase> readCases(Path file) throws IOException {
        List<EvalCase> result = new ArrayList<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (!line.isBlank()) result.add(mapper.readValue(line, EvalCase.class));
        }
        return result;
    }

    private boolean slotsMatch(Map<String, Object> expected, PlanningIntentSlots actual) {
        Map<String, Object> values = new LinkedHashMap<>();
        if (actual.budget() != null) values.put("budget", actual.budget().stripTrailingZeros());
        if (actual.maxHotelPrice() != null) values.put("maxHotelPrice", actual.maxHotelPrice().stripTrailingZeros());
        if (!actual.mustVisit().isEmpty()) values.put("mustVisit", actual.mustVisit());
        if (actual.pacePreference() != null && !actual.pacePreference().isBlank()) values.put("pacePreference", actual.pacePreference());
        if (actual.destination() != null && !actual.destination().isBlank()) values.put("destination", actual.destination());
        if (actual.question() != null && !actual.question().isBlank()) values.put("question", actual.question());
        if (actual.version() != null) values.put("version", actual.version());
        if (expected.size() != values.size()) return false;
        for (Map.Entry<String, Object> entry : expected.entrySet()) {
            Object value = values.get(entry.getKey());
            if (value instanceof BigDecimal decimal && entry.getValue() instanceof Number number) {
                if (decimal.compareTo(new BigDecimal(number.toString())) != 0) return false;
            } else if (!java.util.Objects.equals(value, entry.getValue())) return false;
        }
        return true;
    }

    private String exit(PlanningIntentAction action, PlanningIntentGateDecisionType decision) {
        return switch (decision) {
            case AWAITING_CONFIRMATION -> "CONFIRM_REQUIRED";
            case CLARIFICATION -> action == PlanningIntentAction.UNKNOWN ? "UNRECOGNIZED" : "CLARIFICATION_REQUIRED";
            case SUGGEST_NEW_SESSION -> "NEW_SESSION_SUGGESTED";
            case DIRECT_EXECUTION -> action == PlanningIntentAction.ASK_QUESTION ? "ANSWERED" : "EXECUTED";
        };
    }

    private String report(List<EvalResult> results) {
        long actionOk = results.stream().filter(EvalResult::actionCorrect).count();
        long slotsOk = results.stream().filter(EvalResult::slotsCorrect).count();
        long exitOk = results.stream().filter(EvalResult::exitCorrect).count();
        long dangerousQuestion = dangerous(results, "ASK_QUESTION");
        long dangerousNewSession = dangerous(results, "NEW_SESSION");
        StringBuilder out = new StringBuilder("# 意图识别评测报告\n\n");
        out.append("- 模型：").append(MODEL).append("\n");
        out.append("- 样本数：").append(results.size()).append("\n");
        out.append(String.format("- 动作准确率：%.2f%% (%d/%d)%n", percent(actionOk, results.size()), actionOk, results.size()));
        out.append(String.format("- 槽位准确率：%.2f%% (%d/%d)%n", percent(slotsOk, results.size()), slotsOk, results.size()));
        out.append(String.format("- 出口准确率：%.2f%% (%d/%d)%n%n", percent(exitOk, results.size()), exitOk, results.size()));
        out.append("## 动作混淆矩阵\n\n|期望 \\ 实际|");
        for (PlanningIntentAction action : PlanningIntentAction.values()) out.append(action).append('|');
        out.append("\n|---|").append("---|".repeat(PlanningIntentAction.values().length)).append('\n');
        for (PlanningIntentAction expected : PlanningIntentAction.values()) {
            out.append('|').append(expected).append('|');
            for (PlanningIntentAction actual : PlanningIntentAction.values()) {
                long count = results.stream().filter(r -> r.expected.action().equals(expected.name()) && r.actual.action() == actual).count();
                out.append(count).append('|');
            }
            out.append('\n');
        }
        out.append("\n## 危险误判\n\n");
        out.append("- ASK_QUESTION → REVISE_*：").append(dangerousQuestion).append("\n");
        out.append("- NEW_SESSION → REVISE_*：").append(dangerousNewSession).append("\n\n");
        out.append("## 错误明细\n\n|话术|期望动作|实际动作|期望出口|实际出口|动作|槽位|出口|\n|---|---|---|---|---|---|---|---|\n");
        results.stream().filter(r -> !r.actionCorrect || !r.slotsCorrect || !r.exitCorrect).forEach(r ->
                out.append('|').append(r.expected.utterance().replace("|", "\\|")).append('|')
                        .append(r.expected.action()).append('|').append(r.actual.action()).append('|')
                        .append(r.expected.expectedExit()).append('|').append(r.actualExit).append('|')
                        .append(mark(r.actionCorrect)).append('|').append(mark(r.slotsCorrect)).append('|')
                        .append(mark(r.exitCorrect)).append("|\n"));
        return out.toString();
    }

    private String summaryLine(List<EvalResult> results) {
        long actionOk = results.stream().filter(EvalResult::actionCorrect).count();
        return String.format("INTENT_EVAL total=%d actionAccuracy=%.2f%% dangerous=%d",
                results.size(), percent(actionOk, results.size()),
                dangerous(results, "ASK_QUESTION") + dangerous(results, "NEW_SESSION"));
    }

    private long dangerous(List<EvalResult> results, String expected) {
        return results.stream().filter(r -> r.expected.action().equals(expected)
                && r.actual.action().name().startsWith("REVISE_")).count();
    }

    private double percent(long correct, int total) { return total == 0 ? 0 : correct * 100.0 / total; }
    private String mark(boolean value) { return value ? "✅" : "❌"; }

    private Path findEvalRoot() {
        Path direct = Path.of("eval");
        return Files.isDirectory(direct) ? direct : Path.of("..", "eval");
    }

    record EvalCase(String utterance, String action, Map<String, Object> slots, String expectedExit) {
        EvalCase { slots = slots == null ? Map.of() : Map.copyOf(slots); }
    }
    record EvalResult(EvalCase expected, PlanningIntent actual, String actualExit,
                      boolean actionCorrect, boolean slotsCorrect, boolean exitCorrect) { }
}
