package dev.legate.common.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Zero-dependency TOML loader/writer for {@link LegateConfig}.
 * Avoids shading extra TOML libraries that could conflict across Velocity 3.x/CTD/v4 runtimes.
 */
public final class ConfigLoader {
    public static final String FILE_NAME = "config.toml";

    private ConfigLoader() {
    }

    public static LegateConfig loadOrCreate(Path dataDirectory) throws IOException {
        Files.createDirectories(dataDirectory);
        Path configFile = dataDirectory.resolve(FILE_NAME);
        if (Files.notExists(configFile)) {
            Files.writeString(configFile, defaultToml(), StandardCharsets.UTF_8);
            return LegateConfig.defaults();
        }
        String content = Files.readString(configFile, StandardCharsets.UTF_8);
        return parse(content);
    }

    public static LegateConfig parse(String tomlContent) {
        LegateConfig defaults = LegateConfig.defaults();
        Map<String, String> values = new HashMap<>();
        String section = "";

        for (String rawLine : tomlContent.split("\\R")) {
            String line = stripComment(rawLine).trim();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length() - 1).trim();
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = line.substring(0, eq).trim();
            String value = line.substring(eq + 1).trim();
            String fullKey = section.isEmpty() ? key : section + "." + key;
            values.put(fullKey, value);
        }

        boolean debug = parseBoolean(values.get("debug"), defaults.debug());
        long handshakeTimeout = parseLong(values.get("handshake-timeout-ms"), defaults.handshakeTimeoutMs());
        long resetTimeout = parseLong(values.get("reset-timeout-ms"), defaults.resetTimeoutMs());
        int maxWrapperBytes = (int) Math.min(Integer.MAX_VALUE,
                parseLong(values.get("max-login-wrapper-bytes"), defaults.maxLoginWrapperBytes()));
        List<String> forceForge = parseStringList(values.get("force-forge-servers"), defaults.forceForgeServers());
        List<String> excluded = parseStringList(values.get("excluded-servers"), defaults.excludedServers());

        LegateConfig.Messages defMsg = defaults.messages();
        String resetFailed = parseString(values.get("messages.reset-failed"), defMsg.resetFailed());
        String timeout = parseString(values.get("messages.timeout"), defMsg.timeout());
        String reloaded = parseString(values.get("messages.reloaded"), defMsg.reloaded());

        return new LegateConfig(
                debug,
                handshakeTimeout,
                resetTimeout,
                maxWrapperBytes,
                forceForge,
                excluded,
                new LegateConfig.Messages(resetFailed, timeout, reloaded)
        );
    }

    public static String defaultToml() {
        return """
                # Legate configuration (Forge 1.13–1.20.1 modern forwarding for Velocity / Velocity-CTD / v4)

                # Enable verbose debug logging
                debug = false

                # Timeout (ms) for initial/switched Forge FML2/FML3 handshakes
                handshake-timeout-ms = 10000

                # Timeout (ms) for Forge client reset flow during server switches
                reset-timeout-ms = 8000

                # Maximum allowed payload size (bytes) for a single fml:loginwrapper packet
                max-login-wrapper-bytes = 2097152

                # Server names (supports * and ? wildcards) forced to use Forge handling
                force-forge-servers = []

                # Server names (supports * and ? wildcards) excluded from Forge handling
                excluded-servers = []

                [messages]
                reset-failed = "<red>切换服务器时 Forge 状态重置失败，请重试。"
                timeout = "<red>Forge 握手超时，请稍后重新连接。"
                reloaded = "<green>Legate 配置已重载。"
                """;
    }

    private static String stripComment(String line) {
        boolean inQuotes = false;
        char quoteChar = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '\\' && i + 1 < line.length()) {
                    i++;
                } else if (c == quoteChar) {
                    inQuotes = false;
                }
            } else if (c == '"' || c == '\'') {
                inQuotes = true;
                quoteChar = c;
            } else if (c == '#') {
                return line.substring(0, i);
            }
        }
        return line;
    }

    private static boolean parseBoolean(String raw, boolean fallback) {
        if (raw == null) {
            return fallback;
        }
        if ("true".equalsIgnoreCase(raw)) {
            return true;
        }
        if ("false".equalsIgnoreCase(raw)) {
            return false;
        }
        return fallback;
    }

    private static long parseLong(String raw, long fallback) {
        if (raw == null) {
            return fallback;
        }
        try {
            long parsed = Long.parseLong(raw.replace("_", ""));
            return parsed > 0 ? parsed : fallback;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static String parseString(String raw, String fallback) {
        if (raw == null) {
            return fallback;
        }
        if ((raw.startsWith("\"") && raw.endsWith("\"")) || (raw.startsWith("'") && raw.endsWith("'"))) {
            String inner = raw.substring(1, raw.length() - 1);
            return inner.replace("\\\"", "\"").replace("\\\\", "\\");
        }
        return fallback;
    }

    private static List<String> parseStringList(String raw, List<String> fallback) {
        if (raw == null) {
            return fallback;
        }
        String trimmed = raw.trim();
        if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) {
            return fallback;
        }
        String inner = trimmed.substring(1, trimmed.length() - 1).trim();
        if (inner.isEmpty()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String item : inner.split(",")) {
            String parsed = parseString(item.trim(), null);
            if (parsed != null && !parsed.isEmpty()) {
                result.add(parsed);
            }
        }
        return result;
    }
}
