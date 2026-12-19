package dev.legate.adapter.ctd;

import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.util.ProxyVersion;
import java.util.Locale;

/**
 * Runtime detector for Velocity-CTD forks.
 */
public final class CtdDetector {
    private static final String[] CTD_MARKER_CLASSES = {
            "com.velocitypowered.proxy.ctd.CtdConfig",
            "dev.ctd.velocity.VelocityCtd"
    };

    private CtdDetector() {
    }

    public static boolean isVelocityCtd(ProxyServer server) {
        if (server != null && server.getVersion() != null) {
            ProxyVersion version = server.getVersion();
            if (containsCtd(version.getName())
                    || containsCtd(version.getVendor())
                    || containsCtd(version.getVersion())) {
                return true;
            }
        }
        for (String className : CTD_MARKER_CLASSES) {
            try {
                Class.forName(className, false, CtdDetector.class.getClassLoader());
                return true;
            } catch (ClassNotFoundException ignored) {
                // continue probing
            }
        }
        return false;
    }

    private static boolean containsCtd(String value) {
        return value != null && value.toLowerCase(Locale.ROOT).contains("ctd");
    }
}
