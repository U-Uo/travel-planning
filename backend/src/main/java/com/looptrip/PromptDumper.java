package com.looptrip;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.EnumMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class PromptDumper {
    static final String INSTRUCTION = "### SECTION:INSTRUCTION";
    static final String CONSTRAINT = "### SECTION:CONSTRAINT";
    static final String HISTORY = "### SECTION:HISTORY";
    static final String PROFILE = "### SECTION:PROFILE";

    private static final Logger log = LoggerFactory.getLogger(PromptDumper.class);
    private final Path directory;

    @Autowired
    public PromptDumper(@Value("${looptrip.prompt-dump-dir:logs/prompts}") String directory) {
        this(Path.of(directory));
    }

    PromptDumper(Path directory) {
        this.directory = directory;
    }

    public void dump(String sessionId, int round, String system, String user) {
        try {
            Files.createDirectories(directory);
            Path target = reserveTarget(safeSessionId(sessionId), round);
            String snapshot = "===== ROLE:SYSTEM =====\n" + safe(system)
                    + "\n\n===== ROLE:USER =====\n" + safe(user)
                    + "\n\n===== PARTITION_REPORT =====\n"
                    + partitionReport(system, user);
            Files.writeString(target, snapshot, StandardCharsets.UTF_8,
                    StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException | RuntimeException exception) {
            log.warn("prompt dump failed sessionId={} round={} reason={}",
                    sessionId, round, exception.getMessage());
        }
    }

    private Path reserveTarget(String sessionId, int round) throws IOException {
        String base = sessionId + "-round-" + round;
        for (int attempt = 1; ; attempt++) {
            String suffix = attempt == 1 ? "" : "-" + attempt;
            Path candidate = directory.resolve(base + suffix + ".txt");
            try {
                return Files.createFile(candidate);
            } catch (java.nio.file.FileAlreadyExistsException ignored) {
                // Technical retries retain every attempt; keep looking for the next suffix.
            }
        }
    }

    private String partitionReport(String system, String user) {
        Map<Section, StringBuilder> sections = new EnumMap<>(Section.class);
        for (Section section : Section.values()) sections.put(section, new StringBuilder());
        collectSections(safe(system), sections);
        collectSections(safe(user), sections);
        long total = sections.values().stream().mapToLong(value -> value.length()).sum();
        StringBuilder report = new StringBuilder();
        for (Section section : Section.values()) {
            long characters = sections.get(section).length();
            long estimatedTokens = (long) Math.ceil(characters / 1.5d);
            double percentage = total == 0 ? 0 : characters * 100.0d / total;
            report.append(section.label).append(": characters=").append(characters)
                    .append(", estimatedTokens=").append(estimatedTokens)
                    .append(", percentage=").append(String.format(java.util.Locale.ROOT, "%.2f%%", percentage))
                    .append('\n');
        }
        report.append("PROMPT_TOTAL: characters=").append(total)
                .append(", estimatedTokens=").append((long) Math.ceil(total / 1.5d)).append('\n');
        return report.toString();
    }

    private void collectSections(String prompt, Map<Section, StringBuilder> sections) {
        Section current = null;
        for (String line : prompt.split("\\R", -1)) {
            Section marker = Section.fromMarker(line);
            if (marker != null) {
                current = marker;
            } else if (current != null) {
                StringBuilder content = sections.get(current);
                if (content.length() > 0) content.append('\n');
                content.append(line);
            }
        }
    }

    private String safeSessionId(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return "no-session";
        return sessionId.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private String safe(String value) { return value == null ? "" : value; }

    private enum Section {
        INSTRUCTION_SECTION(INSTRUCTION, "INSTRUCTION"),
        CONSTRAINT_SECTION(CONSTRAINT, "CONSTRAINT"),
        HISTORY_SECTION(HISTORY, "HISTORY"),
        PROFILE_SECTION(PROFILE, "PROFILE");

        private final String marker;
        private final String label;

        Section(String marker, String label) {
            this.marker = marker;
            this.label = label;
        }

        static Section fromMarker(String line) {
            for (Section section : values()) if (section.marker.equals(line)) return section;
            return null;
        }
    }
}
