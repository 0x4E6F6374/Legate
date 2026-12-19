package dev.legate.common.config;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Runtime configuration for Legate, persisted as {@code config.toml}.
 */
public record LegateConfig(
        boolean debug,
        long handshakeTimeoutMs,
        long resetTimeoutMs,
        int maxLoginWrapperBytes,
        List<String> forceForgeServers,
        List<String> excludedServers,
        Messages messages
) {
    public LegateConfig {
        forceForgeServers = List.copyOf(Objects.requireNonNull(forceForgeServers, "forceForgeServers"));
        excludedServers = List.copyOf(Objects.requireNonNull(excludedServers, "excludedServers"));
        Objects.requireNonNull(messages, "messages");
        if (handshakeTimeoutMs <= 0) {
            handshakeTimeoutMs = 10_000L;
        }
        if (resetTimeoutMs <= 0) {
            resetTimeoutMs = 8_000L;
        }
        if (maxLoginWrapperBytes <= 0) {
            maxLoginWrapperBytes = 2 * 1024 * 1024;
        }
    }

    public record Messages(String resetFailed, String timeout, String reloaded) {
        public static Messages defaults() {
            return new Messages(
                    "<red>切换服务器时 Forge 状态重置失败，请重试。",
                    "<red>Forge 握手超时，请稍后重新连接。",
                    "<green>Legate 配置已重载。"
            );
        }
    }

    public static LegateConfig defaults() {
        return new LegateConfig(
                false,
                10_000L,
                8_000L,
                2 * 1024 * 1024,
                List.of(),
                List.of(),
                Messages.defaults()
        );
    }

    public LegateConfig withDebug(boolean newDebug) {
        return new LegateConfig(
                newDebug,
                handshakeTimeoutMs,
                resetTimeoutMs,
                maxLoginWrapperBytes,
                forceForgeServers,
                excludedServers,
                messages
        );
    }

    public boolean isExcluded(String serverName) {
        return matchesAny(serverName, excludedServers);
    }

    public boolean isForcedForge(String serverName) {
        return matchesAny(serverName, forceForgeServers);
    }

    private static boolean matchesAny(String serverName, List<String> patterns) {
        if (serverName == null || patterns.isEmpty()) {
            return false;
        }
        String normalized = serverName.toLowerCase(Locale.ROOT);
        for (String pattern : patterns) {
            if (matchesGlob(normalized, pattern.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    static boolean matchesGlob(String text, String pattern) {
        int t = 0;
        int p = 0;
        int starIdx = -1;
        int matchIdx = 0;
        while (t < text.length()) {
            if (p < pattern.length() && (pattern.charAt(p) == text.charAt(t) || pattern.charAt(p) == '?')) {
                t++;
                p++;
            } else if (p < pattern.length() && pattern.charAt(p) == '*') {
                starIdx = p++;
                matchIdx = t;
            } else if (starIdx != -1) {
                p = starIdx + 1;
                t = ++matchIdx;
            } else {
                return false;
            }
        }
        while (p < pattern.length() && pattern.charAt(p) == '*') {
            p++;
        }
        return p == pattern.length();
    }
}
