package com.looptrip;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

@Repository
public class PlanningSessionFileRepository {
    private final ObjectMapper objectMapper;
    private final Path directory;

    public PlanningSessionFileRepository(ObjectMapper objectMapper,
                                         @Value("${looptrip.session.directory:data/sessions}") String directory) {
        this.objectMapper = objectMapper.copy().findAndRegisterModules();
        this.directory = Path.of(directory).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.directory);
        } catch (IOException exception) {
            throw new IllegalStateException("无法创建会话目录：" + this.directory, exception);
        }
    }

    synchronized void save(PlanningSession session) {
        Path target = path(session.id());
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            objectMapper.writeValue(temporary.toFile(), session.persistence());
            try {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException exception) {
            throw new IllegalStateException("无法保存规划会话 " + session.id(), exception);
        }
    }

    synchronized List<PlanningSession> loadAll() {
        List<PlanningSession> sessions = new ArrayList<>();
        try (var files = Files.list(directory)) {
            for (Path file : files.filter(path -> path.getFileName().toString().endsWith(".json")).toList()) {
                try {
                    sessions.add(objectMapper.readValue(file.toFile(), PlanningSessionPersistence.class).toSession());
                } catch (IOException exception) {
                    throw new IllegalStateException("无法恢复规划会话文件：" + file, exception);
                }
            }
            return sessions;
        } catch (IOException exception) {
            throw new IllegalStateException("无法读取会话目录：" + directory, exception);
        }
    }

    synchronized void delete(String id) {
        try {
            Files.deleteIfExists(path(id));
        } catch (IOException exception) {
            throw new IllegalStateException("无法删除过期规划会话 " + id, exception);
        }
    }

    private Path path(String id) {
        if (id == null || !id.matches("[A-Za-z0-9-]+")) throw new IllegalArgumentException("会话 ID 格式错误");
        return directory.resolve(id + ".json");
    }
}
