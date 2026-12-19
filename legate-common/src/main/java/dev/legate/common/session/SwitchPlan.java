package dev.legate.common.session;

import dev.legate.common.config.LegateConfig;
import dev.legate.common.protocol.FmlVersion;
import dev.legate.common.protocol.ServerFlavor;

/**
 * Server-switch transition decision computed from client FML version, source/target flavors,
 * and {@link LegateConfig} server rules.
 */
public enum SwitchPlan {
    /** Vanilla/non-Forge client or excluded server: do not interfere. */
    PASSTHROUGH,
    /** Initial connection to a Forge backend: preserve marker and isolate login plugin IDs. */
    INITIAL_FORGE_LOGIN,
    /** Forge -> Forge switch: trigger FML reset and coordinate new backend handshake. */
    FORGE_TO_FORGE_RESET,
    /** Forge -> Vanilla switch: strip FML marker and clear stale Forge state. */
    FORGE_TO_VANILLA,
    /** Vanilla -> Forge switch (after prior Forge session): restore marker and replay handshake. */
    VANILLA_TO_FORGE;

    public boolean requiresReset() {
        return this == FORGE_TO_FORGE_RESET;
    }

    public boolean stripsFmlMarker() {
        return this == FORGE_TO_VANILLA;
    }

    public boolean preservesFmlMarker() {
        return this == INITIAL_FORGE_LOGIN
                || this == FORGE_TO_FORGE_RESET
                || this == VANILLA_TO_FORGE;
    }

    public static SwitchPlan decide(
            FmlVersion clientFmlVersion,
            ServerFlavor currentFlavor,
            ServerFlavor targetFlavor,
            String targetServerName,
            boolean hasCurrentServer,
            LegateConfig config
    ) {
        if (clientFmlVersion == null || !clientFmlVersion.isForge()) {
            return PASSTHROUGH;
        }
        if (config != null && config.isExcluded(targetServerName)) {
            return currentFlavor.isForge() ? FORGE_TO_VANILLA : PASSTHROUGH;
        }

        boolean targetIsForge = targetFlavor.isForge()
                || (config != null && config.isForcedForge(targetServerName));

        if (!hasCurrentServer) {
            return targetIsForge ? INITIAL_FORGE_LOGIN : PASSTHROUGH;
        }

        if (currentFlavor.isForge() && targetIsForge) {
            return FORGE_TO_FORGE_RESET;
        }
        if (currentFlavor.isForge() && !targetIsForge) {
            return FORGE_TO_VANILLA;
        }
        if (!currentFlavor.isForge() && targetIsForge) {
            return VANILLA_TO_FORGE;
        }
        return PASSTHROUGH;
    }
}
