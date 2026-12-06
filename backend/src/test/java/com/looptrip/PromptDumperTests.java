package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PromptDumperTests {
    @TempDir
    Path tempDir;

    @Test
    void writesCompleteRolesAndFourSectionReport() throws Exception {
        PromptDumper dumper = new PromptDumper(tempDir.resolve("logs/prompts"));
        String system = PromptDumper.INSTRUCTION + "\n完整系统指令\n"
                + PromptDumper.CONSTRAINT + "\n完整约束内容";
        String user = PromptDumper.PROFILE + "\n完整用户画像\n"
                + PromptDumper.HISTORY + "\n完整历史内容";

        dumper.dump("session-123", 2, system, user);

        Path dump = tempDir.resolve("logs/prompts/session-123-round-2.txt");
        String content = Files.readString(dump, StandardCharsets.UTF_8);
        assertThat(content).contains("===== ROLE:SYSTEM =====", system,
                "===== ROLE:USER =====", user, "===== PARTITION_REPORT =====")
                .contains("INSTRUCTION: characters=", "CONSTRAINT: characters=",
                        "HISTORY: characters=", "PROFILE: characters=",
                        "PROMPT_TOTAL: characters=", "estimatedTokens=", "percentage=");
    }

    @Test
    void sameSessionAndRoundUseRetrySuffixWithoutOverwritingFirstDump() throws Exception {
        PromptDumper dumper = new PromptDumper(tempDir);
        String system = PromptDumper.INSTRUCTION + "\nfirst-system\n"
                + PromptDumper.CONSTRAINT + "\nconstraints";
        String firstUser = PromptDumper.PROFILE + "\nfirst-user\n"
                + PromptDumper.HISTORY + "\nnone";
        String retryUser = PromptDumper.PROFILE + "\nretry-user\n"
                + PromptDumper.HISTORY + "\nnone";

        dumper.dump("session-retry", 1, system, firstUser);
        dumper.dump("session-retry", 1, system, retryUser);
        dumper.dump("session-retry", 1, system, retryUser + "-third");

        Path first = tempDir.resolve("session-retry-round-1.txt");
        assertThat(Files.readString(first)).contains("first-user").doesNotContain("retry-user");
        assertThat(tempDir.resolve("session-retry-round-1-2.txt")).exists();
        assertThat(tempDir.resolve("session-retry-round-1-3.txt")).exists();
    }

    @Test
    void writeFailureIsSwallowed() throws Exception {
        Path fileInsteadOfDirectory = tempDir.resolve("not-a-directory");
        Files.writeString(fileInsteadOfDirectory, "occupied");
        PromptDumper dumper = new PromptDumper(fileInsteadOfDirectory);

        assertThatCode(() -> dumper.dump("session-failure", 1,
                PromptDumper.INSTRUCTION + "\nsystem",
                PromptDumper.PROFILE + "\nuser")).doesNotThrowAnyException();
    }
}
