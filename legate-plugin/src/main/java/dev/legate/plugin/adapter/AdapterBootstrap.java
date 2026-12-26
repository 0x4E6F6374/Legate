package dev.legate.plugin.adapter;

import com.velocitypowered.api.proxy.ProxyServer;
import dev.legate.adapter.ctd.CtdDetector;
import dev.legate.adapter.ctd.VelocityCtdAdapter;
import dev.legate.adapter.v3.VelocityV3Adapter;
import dev.legate.adapter.v4.V4Detector;
import dev.legate.adapter.v4.VelocityV4Adapter;
import dev.legate.common.spi.PlatformAdapter;
import org.slf4j.Logger;

/**
 * Selects and initializes the best {@link PlatformAdapter} at runtime.
 */
public final class AdapterBootstrap {
    private AdapterBootstrap() {
    }

    public static PlatformAdapter selectAndInitialize(ProxyServer server, Logger logger) {
        PlatformAdapter adapter;
        boolean ok;
        if (CtdDetector.isVelocityCtd(server)) {
            adapter = new VelocityCtdAdapter();
            ok = adapter.initialize(server);
        } else if (V4Detector.isVelocityV4(server)) {
            VelocityV3Adapter reflectiveV4 = new VelocityV3Adapter();
            boolean initialized = reflectiveV4.initialize(server);
            if (initialized || reflectiveV4.capabilities().canInjectClientPipeline()) {
                adapter = reflectiveV4;
                ok = initialized;
            } else {
                logger.warn("VelocityV3Adapter probe failed on Velocity 4.x ({}); falling back to VelocityV4Adapter.",
                        reflectiveV4.capabilities());
                adapter = new VelocityV4Adapter();
                ok = adapter.initialize(server);
            }
        } else {
            adapter = new VelocityV3Adapter();
            ok = adapter.initialize(server);
        }

        logger.info("Initialized platform adapter: {} ({}) [modernForge={}, seamlessSwitch={}]",
                adapter.flavor().displayName(),
                adapter.getClass().getSimpleName(),
                adapter.capabilities().supportsModernForge(),
                adapter.capabilities().supportsSeamlessSwitch());

        if (!ok) {
            logger.warn("Platform adapter {} reported limited capabilities; check '/legate status' for details.",
                    adapter.flavor().displayName());
        }
        return adapter;
    }
}
