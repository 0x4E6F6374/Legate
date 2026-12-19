package dev.legate.plugin.listener;

import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.connection.PreLoginEvent;
import com.velocitypowered.api.event.player.KickedFromServerEvent;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import dev.legate.common.protocol.FmlMarkerCodec;
import dev.legate.common.protocol.FmlVersion;
import dev.legate.common.session.ConnectionContext;
import dev.legate.common.session.SessionRegistry;
import dev.legate.common.session.SwitchPlan;
import dev.legate.common.spi.PlatformAdapter;
import dev.legate.common.spi.SessionBridge;
import dev.legate.plugin.netty.LegateBackendHandler;
import dev.legate.plugin.netty.LegateClientHandler;
import dev.legate.plugin.switchflow.SwitchOrchestrator;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Velocity event listeners wiring {@link SessionRegistry}, {@link PlatformAdapter}, Netty pipeline
 * handlers, and {@link SwitchOrchestrator}.
 */
public final class ConnectionListeners {
    private final PlatformAdapter adapter;
    private final SessionRegistry sessions;
    private final SwitchOrchestrator orchestrator;
    private final SessionBridge bridge;
    private final Map<String, FmlMarkerCodec.ParsedAddress> preLoginHandshakes = new ConcurrentHashMap<>();

    public ConnectionListeners(
            PlatformAdapter adapter,
            SessionRegistry sessions,
            SwitchOrchestrator orchestrator,
            SessionBridge bridge
    ) {
        this.adapter = adapter;
        this.sessions = sessions;
        this.orchestrator = orchestrator;
        this.bridge = bridge;
    }

    @Subscribe(order = PostOrder.FIRST)
    public void onPreLogin(PreLoginEvent event) {
        Optional<String> rawAddr = adapter.readHandshakeAddress(event.getConnection());
        if (rawAddr.isEmpty()) {
            return;
        }
        FmlMarkerCodec.ParsedAddress parsed = FmlMarkerCodec.parse(rawAddr.get());
        if (parsed.isForge()) {
            preLoginHandshakes.put(event.getUsername().toLowerCase(), parsed);
            bridge.debug("PreLogin detected {} for {} (protocol={})",
                    parsed.fmlVersion(), event.getUsername(),
                    adapter.readClientProtocolVersion(event.getConnection()));
        }
    }

    @Subscribe(order = PostOrder.FIRST)
    public void onLogin(LoginEvent event) {
        Player player = event.getPlayer();
        int protocol = player.getProtocolVersion().getProtocol();
        ConnectionContext context = sessions.getOrCreate(player.getUniqueId(), player.getUsername(), protocol);

        FmlMarkerCodec.ParsedAddress parsed = preLoginHandshakes.remove(player.getUsername().toLowerCase());
        if (parsed != null) {
            context.setClientFmlVersion(parsed.fmlVersion());
            context.replayCache().recordClientHandshake(parsed.rawAddress(), parsed.fmlVersion());
            bridge.onClientHandshakeDetected(context, parsed.rawAddress(), parsed.fmlVersion());
        } else {
            FmlVersion inferred = FmlVersion.NONE;
            context.setClientFmlVersion(inferred);
        }

        if (context.clientFmlVersion().isForge()) {
            adapter.injectClientHandler(player, LegateClientHandler.HANDLER_NAME,
                    new LegateClientHandler(context, bridge));
        }
    }

    @Subscribe(order = PostOrder.EARLY)
    public void onServerPreConnect(ServerPreConnectEvent event) {
        Player player = event.getPlayer();
        RegisteredServer target = event.getOriginalServer();
        Optional<ConnectionContext> ctxOpt = sessions.find(player.getUniqueId());
        if (ctxOpt.isEmpty()) {
            return;
        }
        ConnectionContext context = ctxOpt.get();
        if (!context.clientFmlVersion().isForge()) {
            return;
        }

        SwitchPlan plan = orchestrator.planSwitch(player, context, target);
        orchestrator.executePreConnect(player, context, target, plan);
    }

    @Subscribe
    public void onServerConnected(ServerConnectedEvent event) {
        Player player = event.getPlayer();
        ServerConnection serverConn = event.getServer().getServerInfo() == null
                ? null
                : player.getCurrentServer().orElse(null);
        String serverName = event.getServer().getServerInfo().getName();

        sessions.find(player.getUniqueId()).ifPresent(context -> {
            if (context.clientFmlVersion().isForge() && serverConn != null) {
                adapter.injectBackendHandler(serverConn, LegateBackendHandler.HANDLER_NAME,
                        new LegateBackendHandler(context, serverName, bridge));
            }
            orchestrator.onServerConnected(context, serverName);
        });
    }

    @Subscribe
    public void onKickedFromServer(KickedFromServerEvent event) {
        Player player = event.getPlayer();
        sessions.find(player.getUniqueId()).ifPresent(context -> {
            bridge.debug("Player {} kicked from {} during state {}",
                    player.getUsername(),
                    event.getServer().getServerInfo().getName(),
                    context.switchState());
            context.resetTransientSwitchState();
        });
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        Player player = event.getPlayer();
        preLoginHandshakes.remove(player.getUsername().toLowerCase());
        adapter.removeHandler(player, LegateClientHandler.HANDLER_NAME);
        sessions.remove(player.getUniqueId());
    }
}
