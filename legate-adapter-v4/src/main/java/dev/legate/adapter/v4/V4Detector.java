package dev.legate.adapter.v4;

import com.velocitypowered.api.proxy.ProxyServer;

/**
 * Forward-compatible runtime detector for Velocity 4.x.
 */
public final class V4Detector {
    private V4Detector() {
    }

    public static boolean isVelocityV4(ProxyServer server) {
        if (server == null || server.getVersion() == null) {
            return false;
        }
        String version = server.getVersion().getVersion();
        if (version == null) {
            return false;
        }
        String trimmed = version.trim();
        return trimmed.startsWith("4.") || trimmed.equals("4");
    }
}
