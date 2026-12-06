package com.looptrip;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Repository;

@Repository
public class UserProfileFileRepository {
    private final ObjectMapper objectMapper;
    private final Path directory;
    private final PreferenceProperties properties;

    public UserProfileFileRepository(ObjectMapper objectMapper, PreferenceProperties properties) {
        this.objectMapper = objectMapper.copy().findAndRegisterModules();
        this.properties = properties;
        this.directory = Path.of(properties.getDirectory()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(directory);
        } catch (IOException exception) {
            throw new IllegalStateException("无法创建画像目录：" + directory, exception);
        }
    }

    public synchronized UserPreferenceData load(String rawUserId) {
        String userId = normalizeUserId(rawUserId);
        Path file = path(userId);
        if (!Files.exists(file)) return UserPreferenceData.empty(userId, properties.isEnabled());
        try {
            return objectMapper.readValue(file.toFile(), UserPreferenceData.class);
        } catch (IOException exception) {
            throw new IllegalStateException("无法读取用户画像：" + userId, exception);
        }
    }

    public synchronized void save(UserPreferenceData data) {
        Path target = path(data.userId());
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            objectMapper.writeValue(temporary.toFile(), data);
            try {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException exception) {
            throw new IllegalStateException("无法保存用户画像：" + data.userId(), exception);
        }
    }

    public synchronized void delete(String rawUserId) {
        try {
            Files.deleteIfExists(path(normalizeUserId(rawUserId)));
        } catch (IOException exception) {
            throw new IllegalStateException("无法清空用户画像", exception);
        }
    }

    static String normalizeUserId(String value) {
        String userId = value == null || value.isBlank() ? "course-demo-user" : value.strip();
        if (!userId.matches("[A-Za-z0-9_-]{1,80}")) throw new IllegalArgumentException("用户 ID 格式错误");
        return userId;
    }

    private Path path(String userId) { return directory.resolve(userId + ".json"); }
}
