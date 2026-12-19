package dev.legate.adapter.v4;

import com.velocitypowered.api.proxy.InboundConnection;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.util.ProxyVersion;
import dev.legate.common.protocol.FmlVersion;
import dev.legate.common.session.SwitchPlan;
import dev.legate.common.spi.AdapterDiagnostics;
import dev.legate.common.spi.PlatformAdapter;
import dev.legate.common.spi.PlatformCapabilities;
import dev.legate.common.spi.PlatformFlavor;
import dev.legate.common.spi.SessionBridge;
import java.util.List;
import java.util.Optional;

/**
 * Forward-compatible Velocity v4 adapter skeleton.
 *
 * <p>Prevents startup crashes when running on Velocity 4.x by isolating version checks and
 * surfacing clear diagnostics until v4 internal APIs stabilize.
 */
public final class VelocityV4Adapter implements PlatformAdapter {
    private static final PlatformCapabilities CAPABILITIES = PlatformCapabilities.none();

    @Override
    public PlatformFlavor flavor() {
        return PlatformFlavor.VELOCITY_4;
    }

    @Override
    public PlatformCapabilities capabilities() {
        return CAPABILITIES;
    }

    @Override
    public boolean initialize(ProxyServer server) {
        return false;
    }

    @Override
    public Optional<String> readHandshakeAddress(InboundConnection connection) {
        return Optional.empty();
    }

    @Override
    public boolean rewriteHandshakeAddress(InboundConnection connection, String newAddress) {
        return false;
    }

    @Override
    public int readClientProtocolVersion(InboundConnection connection) {
        if (connection == null || connection.getProtocolVersion() == null) {
            return -1;
        }
        return connection.getProtocolVersion().getProtocol();
    }

    @Override
    public boolean injectClientHandler(Player player, String handlerName, Object channelHandler) {
        return false;
    }

    @Override
    public boolean injectBackendHandler(ServerConnection serverConnection, String handlerName, Object channelHandler) {
        return false;
    }

    @Override
    public boolean removeHandler(Player player, String handlerName) {
        return false;
    }

    @Override
    public boolean sendResetSignal(Player player, FmlVersion clientFmlVersion) {
        return false;
    }

    @Override
    public boolean prepareServerSwitch(Player player, RegisteredServer target, SwitchPlan plan, SessionBridge bridge) {
        bridge.debug("Velocity v4 adapter running in safe degradation mode for {}", player.getUsername());
        return false;
    }

    @Override
    public AdapterDiagnostics diagnostics(ProxyServer server) {
        ProxyVersion ver = server.getVersion();
        return new AdapterDiagnostics(
                flavor(),
                ver.getName(),
                ver.getVersion(),
                ver.getVendor(),
                getClass().getName(),
                CAPABILITIES,
                List.of("Velocity 4.x detected: running safe degradation adapter until v4 internal bindings are enabled.")
        );
    }
}
