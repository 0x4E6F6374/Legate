package dev.legate.adapter.ctd;

import com.velocitypowered.api.proxy.ProxyServer;
import dev.legate.adapter.v3.VelocityV3Adapter;
import dev.legate.common.spi.PlatformFlavor;
import java.util.List;

/**
 * {@link dev.legate.common.spi.PlatformAdapter} specialized for Velocity-CTD.
 *
 * <p>Reuses the cached reflective internals of {@link VelocityV3Adapter} while isolating
 * Velocity-CTD specific detection and diagnostic hooks.
 */
public final class VelocityCtdAdapter extends VelocityV3Adapter {
    @Override
    protected PlatformFlavor resolveFlavor(ProxyServer server) {
        return PlatformFlavor.VELOCITY_CTD;
    }

    @Override
    protected void addAdditionalNotes(List<String> notes) {
        notes.add("Velocity-CTD fork detected; using isolated CTD compatibility adapter.");
    }
}
