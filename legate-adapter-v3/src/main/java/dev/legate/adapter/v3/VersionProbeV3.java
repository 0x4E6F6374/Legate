package dev.legate.adapter.v3;

import com.velocitypowered.api.proxy.ProxyServer;
import dev.legate.common.spi.PlatformFlavor;

/**
 * Classifies standard Velocity 3.3.x / 3.4.x / 3.5.x runtimes from {@link ProxyServer#getVersion()}.
 */
public final class VersionProbeV3 {
    private VersionProbeV3() {
    }

    public static PlatformFlavor detect(ProxyServer server) {
        if (server == null || server.getVersion() == null) {
            return PlatformFlavor.UNKNOWN_FALLBACK;
        }
        String version = server.getVersion().getVersion();
        if (version == null) {
            return PlatformFlavor.UNKNOWN_FALLBACK;
        }
        String trimmed = version.trim();
        if (trimmed.startsWith("4.") || trimmed.equals("4")) {
            return PlatformFlavor.VELOCITY_4;
        }
        if (trimmed.startsWith("3.5")) {
            return PlatformFlavor.VELOCITY_3_5;
        }
        if (trimmed.startsWith("3.4")) {
            return PlatformFlavor.VELOCITY_3_4;
        }
        if (trimmed.startsWith("3.3")) {
            return PlatformFlavor.VELOCITY_3_3;
        }
        return PlatformFlavor.UNKNOWN_FALLBACK;
    }
}
