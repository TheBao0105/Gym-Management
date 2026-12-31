package com.gymmanagement.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tự động nạp biến cấu hình từ file .env bất kể thư mục làm việc khi khởi chạy
 * (thư mục gốc dự án, thư mục backend/, IDE launcher hoặc file JAR trong target/).
 */
public class DotenvEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    private static final String PROPERTY_SOURCE_NAME = "gymDotenv";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        loadDotenv(environment, application);
        validatePaymentDatabase(environment);
    }

    private void loadDotenv(ConfigurableEnvironment environment, SpringApplication application) {
        Map<String, Object> loaded = new LinkedHashMap<>();
        for (Path candidate : resolveCandidatePaths(application)) {
            if (Files.isRegularFile(candidate)) {
                parseEnvFile(candidate, loaded);
            }
        }

        loaded.keySet().removeIf(key -> StringUtils.hasText(environment.getProperty(key)));
        if (!loaded.isEmpty()) {
            environment.getPropertySources().addLast(new MapPropertySource(PROPERTY_SOURCE_NAME, loaded));
        }
    }

    // Kiểm tra trước khi Flyway hoặc tác vụ nền có thể ghi vào database khác chế độ.
    private static void validatePaymentDatabase(ConfigurableEnvironment env) {
        String mode = env.getProperty("gym.sepay.mode");
        if (mode == null) return;
        if (!"TEST".equals(mode) && !"LIVE".equals(mode)) {
            throw new IllegalStateException("GYM_SEPAY_MODE phải là TEST hoặc LIVE.");
        }
        String other = "TEST".equals(mode) ? "LIVE" : "TEST";
        String activeDb = databaseName(env.getRequiredProperty("spring.datasource.url"));
        String otherDb = databaseName(env.getRequiredProperty("gym.db." + other));
        if (activeDb.equalsIgnoreCase(otherDb)) {
            throw new IllegalStateException("GYM_TEST_DB_URL và DB_URL phải dùng hai database khác nhau.");
        }
    }

    private static String databaseName(String url) {
        String name = null;
        for (String property : url.split(";")) {
            String[] pair = property.split("=", 2);
            if (pair.length == 2 && pair[0].trim().matches("(?i)database(Name)?") && !pair[1].isBlank()) {
                if (name != null) {
                    throw new IllegalStateException("URL SQL Server chỉ được đặt databaseName một lần.");
                }
                name = pair[1].replace("{", "").replace("}", "").strip();
            }
        }
        if (!StringUtils.hasText(name)) {
            throw new IllegalStateException("URL SQL Server phải chỉ rõ databaseName cho SePay TEST và LIVE.");
        }
        return name;
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }

    private Set<Path> resolveCandidatePaths(SpringApplication application) {
        Set<Path> candidates = new LinkedHashSet<>();
        addNormalized(candidates, Path.of(".env"));
        addNormalized(candidates, Path.of("backend", ".env"));
        addNormalized(candidates, Path.of("..", ".env"));
        addNormalized(candidates, Path.of("..", "backend", ".env"));

        try {
            Class<?> mainClass = application != null && application.getMainApplicationClass() != null
                    ? application.getMainApplicationClass()
                    : DotenvEnvironmentPostProcessor.class;
            if (mainClass.getProtectionDomain() != null
                    && mainClass.getProtectionDomain().getCodeSource() != null
                    && mainClass.getProtectionDomain().getCodeSource().getLocation() != null) {
                URI uri = mainClass.getProtectionDomain().getCodeSource().getLocation().toURI();
                if ("file".equalsIgnoreCase(uri.getScheme())) {
                    Path cursor = Path.of(uri).toAbsolutePath().normalize();
                    for (int i = 0; i < 4 && cursor != null; i++) {
                        addNormalized(candidates, cursor.resolve(".env"));
                        addNormalized(candidates, cursor.resolve("backend").resolve(".env"));
                        cursor = cursor.getParent();
                    }
                }
            }
        } catch (Exception ignored) {
            // Bỏ qua nếu chạy từ nguồn không phải file cục bộ
        }

        return candidates;
    }

    private static void addNormalized(Set<Path> set, Path path) {
        try {
            set.add(path.toAbsolutePath().normalize());
        } catch (Exception ignored) {
        }
    }

    private static void parseEnvFile(Path file, Map<String, Object> target) {
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (i == 0 && line.startsWith("\uFEFF")) {
                    line = line.substring(1);
                }
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                if (trimmed.startsWith("export ")) {
                    trimmed = trimmed.substring(7).trim();
                }
                int eqIdx = trimmed.indexOf('=');
                if (eqIdx <= 0) {
                    continue;
                }
                String key = trimmed.substring(0, eqIdx).trim();
                String value = unquote(trimmed.substring(eqIdx + 1).trim());
                if (!key.isEmpty() && StringUtils.hasText(value)) {
                    target.putIfAbsent(key, value);
                }
            }
        } catch (IOException ignored) {
        }
    }

    private static String unquote(String raw) {
        if (raw.length() >= 2) {
            if ((raw.startsWith("\"") && raw.endsWith("\""))
                    || (raw.startsWith("'") && raw.endsWith("'"))) {
                return raw.substring(1, raw.length() - 1).trim();
            }
        }
        return raw;
    }
}
