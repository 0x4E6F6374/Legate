package dev.legate.plugin.compat;

import com.velocitypowered.api.proxy.ProxyServer;
import java.util.ArrayList;
import java.util.List;

/**
 * Soft-detects proxy plugins that commonly coexist with Forge forwarding (Geyser, Floodgate, ViaVersion)
 * without adding hard compile/runtime dependencies.
 */
public record PluginCompatDetector(boolean hasGeyser, boolean hasFloodgate, boolean hasViaVersion) {
    public static PluginCompatDetector detect(ProxyServer server) {
        return new PluginCompatDetector(
                server.getPluginManager().isLoaded("geyser"),
                server.getPluginManager().isLoaded("floodgate"),
                server.getPluginManager().isLoaded("viaversion")
        );
    }

    public List<String> detectedNames() {
        List<String> names = new ArrayList<>();
        if (hasGeyser) {
            names.add("Geyser");
        }
        if (hasFloodgate) {
            names.add("Floodgate");
        }
        if (hasViaVersion) {
            names.add("ViaVersion");
        }
        return List.copyOf(names);
    }

    public String summary() {
        List<String> names = detectedNames();
        return names.isEmpty() ? "none" : String.join(", ", names);
    }
}
