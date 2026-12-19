package dev.legate.common.spi;

import com.velocitypowered.api.proxy.InboundConnection;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import dev.legate.common.protocol.FmlVersion;
import dev.legate.common.session.SwitchPlan;
import java.util.Optional;

/**
 * Isolated platform adapter SPI separating Velocity 3.3–3.5, Velocity-CTD, and future
 * Velocity v4 internals from the core plugin logic.
 */
public interface PlatformAdapter {
    PlatformFlavor flavor();

    PlatformCapabilities capabilities();

    boolean initialize(ProxyServer server);

    default boolean installChannelHooks(ProxyServer server, SessionBridge bridge) {
        return false;
    }

    Optional<String> readHandshakeAddress(InboundConnection connection);

    boolean rewriteHandshakeAddress(InboundConnection connection, String newAddress);

    int readClientProtocolVersion(InboundConnection connection);

    boolean injectClientHandler(Player player, String handlerName, Object channelHandler);

    boolean injectBackendHandler(ServerConnection serverConnection, String handlerName, Object channelHandler);

    boolean removeHandler(Player player, String handlerName);

    boolean sendResetSignal(Player player, FmlVersion clientFmlVersion);

    boolean prepareServerSwitch(Player player, RegisteredServer target, SwitchPlan plan, SessionBridge bridge);

    AdapterDiagnostics diagnostics(ProxyServer server);
}
