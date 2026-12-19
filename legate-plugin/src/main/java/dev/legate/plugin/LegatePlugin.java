package dev.legate.plugin;

import com.google.inject.Inject;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import dev.legate.common.config.ConfigLoader;
import dev.legate.common.config.LegateConfig;
import dev.legate.common.protocol.FmlVersion;
import dev.legate.common.session.ConnectionContext;
import dev.legate.common.session.SessionRegistry;
import dev.legate.common.session.SwitchPlan;
import dev.legate.common.spi.PlatformAdapter;
import dev.legate.common.spi.SessionBridge;
import dev.legate.plugin.adapter.AdapterBootstrap;
import dev.legate.plugin.command.LegateCommand;
import dev.legate.plugin.compat.PluginCompatDetector;
import dev.legate.plugin.listener.ConnectionListeners;
import dev.legate.plugin.switchflow.SwitchOrchestrator;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;

/**
 * Legate Velocity plugin entrypoint.
 */
@Plugin(
        id = "legate",
        name = "Legate",
        version = "0.1.0-SNAPSHOT",
        description = "Forge 1.13-1.20.1 modern forwarding bridge for Velocity, Velocity-CTD, and v4."
)
public final class LegatePlugin implements SessionBridge {
    private final ProxyServer server;
    private final Logger logger;
    private final Path dataDirectory;
    private final SessionRegistry sessions = new SessionRegistry();
    private final AtomicReference<LegateConfig> configRef = new AtomicReference<>(LegateConfig.defaults());

    private volatile PlatformAdapter adapter;
    private volatile PluginCompatDetector compat;

    @Inject
    public LegatePlugin(ProxyServer server, Logger logger, @DataDirectory Path dataDirectory) {
        this.server = server;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
    }

    @Subscribe
    public void onProxyInitialize(ProxyInitializeEvent event) {
        reloadConfig();
        this.adapter = AdapterBootstrap.selectAndInitialize(server, logger);
        boolean hooksInstalled = adapter.installChannelHooks(server, this);
        logger.info("Netty handshake initializer hooks: {}", hooksInstalled ? "installed" : "unavailable");
        this.compat = PluginCompatDetector.detect(server);
        if (!compat.detectedNames().isEmpty()) {
            logger.info("Detected coexisting proxy plugins: {}", compat.summary());
        }

        SwitchOrchestrator orchestrator = new SwitchOrchestrator(server, this, adapter, configRef::get, this);
        ConnectionListeners listeners = new ConnectionListeners(adapter, sessions, orchestrator, this);
        server.getEventManager().register(this, listeners);

        CommandManager cmdManager = server.getCommandManager();
        cmdManager.register(
                cmdManager.metaBuilder("legate").plugin(this).build(),
                new LegateCommand(this, server, sessions)
        );
        logger.info("Legate initialized successfully.");
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        sessions.clear();
        logger.info("Legate shut down.");
    }

    public void reloadConfig() {
        try {
            configRef.set(ConfigLoader.loadOrCreate(dataDirectory));
        } catch (IOException e) {
            logger.error("Failed to load {}, keeping previous configuration.", ConfigLoader.FILE_NAME, e);
        }
    }

    public void setDebug(boolean debug) {
        configRef.updateAndGet(cfg -> cfg.withDebug(debug));
    }

    public LegateConfig config() {
        return configRef.get();
    }

    public PlatformAdapter adapter() {
        return adapter;
    }

    public PluginCompatDetector compat() {
        return compat;
    }

    @Override
    public void onClientHandshakeDetected(ConnectionContext context, String rawAddress, FmlVersion fmlVersion) {
        debug("Recorded client handshake for {}: {} ({})", context.username(), fmlVersion, rawAddress);
    }

    @Override
    public void onResetTriggered(ConnectionContext context, String targetServerName, SwitchPlan plan) {
        debug("Triggered reset for {} -> {} (plan={})", context.username(), targetServerName, plan);
    }

    @Override
    public void onResetCompleted(ConnectionContext context, String targetServerName) {
        debug("Completed reset for {} -> {}", context.username(), targetServerName);
    }

    @Override
    public void onResetFailed(ConnectionContext context, String targetServerName, Throwable cause) {
        logger.warn("Forge reset failed for {} -> {}: {}",
                context.username(), targetServerName, cause == null ? "unknown" : cause.getMessage());
    }

    @Override
    public void debug(String message, Object... args) {
        if (configRef.get().debug()) {
            logger.info("[DEBUG] " + message, args);
        }
    }
}
