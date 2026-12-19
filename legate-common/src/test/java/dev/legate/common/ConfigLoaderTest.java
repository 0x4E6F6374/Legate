package dev.legate.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.legate.common.config.ConfigLoader;
import dev.legate.common.config.LegateConfig;
import org.junit.jupiter.api.Test;

class ConfigLoaderTest {
    @Test
    void parsesDefaultToml() {
        LegateConfig cfg = ConfigLoader.parse(ConfigLoader.defaultToml());
        assertFalse(cfg.debug());
        assertEquals(10_000L, cfg.handshakeTimeoutMs());
        assertEquals(8_000L, cfg.resetTimeoutMs());
        assertEquals(2 * 1024 * 1024, cfg.maxLoginWrapperBytes());
        assertTrue(cfg.forceForgeServers().isEmpty());
        assertTrue(cfg.excludedServers().isEmpty());
    }

    @Test
    void parsesCustomValuesAndWildcardLists() {
        String custom = """
                debug = true
                handshake-timeout-ms = 15000
                reset-timeout-ms = invalid
                force-forge-servers = ["forge-*", "modded1"]
                excluded-servers = ["lobby*"]

                [messages]
                reloaded = "<aqua>Reloaded!"
                """;
        LegateConfig cfg = ConfigLoader.parse(custom);
        assertTrue(cfg.debug());
        assertEquals(15_000L, cfg.handshakeTimeoutMs());
        assertEquals(8_000L, cfg.resetTimeoutMs()); // fallback on invalid value
        assertTrue(cfg.isForcedForge("forge-survival"));
        assertTrue(cfg.isForcedForge("MODDED1"));
        assertTrue(cfg.isExcluded("lobby-01"));
        assertFalse(cfg.isExcluded("forge-01"));
        assertEquals("<aqua>Reloaded!", cfg.messages().reloaded());
    }
}
