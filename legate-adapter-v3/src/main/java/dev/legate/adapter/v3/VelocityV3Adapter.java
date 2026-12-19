package dev.legate.adapter.v3;

import com.velocitypowered.api.proxy.InboundConnection;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.util.ProxyVersion;
import dev.legate.common.protocol.FmlVersion;
import dev.legate.common.protocol.LoginWrapperPacket;
import dev.legate.common.session.SwitchPlan;
import dev.legate.common.spi.AdapterDiagnostics;
import dev.legate.common.spi.PlatformAdapter;
import dev.legate.common.spi.PlatformCapabilities;
import dev.legate.common.spi.PlatformFlavor;
import dev.legate.common.spi.SessionBridge;
import io.netty.channel.Channel;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * {@link PlatformAdapter} implementation for Velocity 3.3.0 – 3.5.0.
 */
public class VelocityV3Adapter implements PlatformAdapter {
    protected final VelocityInternals internals = new VelocityInternals();
    private volatile PlatformFlavor detectedFlavor = PlatformFlavor.UNKNOWN_FALLBACK;
    private volatile PlatformCapabilities capabilities = PlatformCapabilities.none();

    @Override
    public PlatformFlavor flavor() {
        return detectedFlavor;
    }

    @Override
    public PlatformCapabilities capabilities() {
        return capabilities;
    }

    @Override
    public boolean initialize(ProxyServer server) {
        this.detectedFlavor = resolveFlavor(server);
        this.internals.initializeStaticProbes();
        this.capabilities = internals.probe(null);
        return capabilities.supportsModernForge();
    }

    @Override
    public boolean installChannelHooks(ProxyServer server, SessionBridge bridge) {
        boolean installed = internals.installChannelHooks(server, bridge);
        this.capabilities = internals.probe(null);
        return installed;
    }

    protected PlatformFlavor resolveFlavor(ProxyServer server) {
        return VersionProbeV3.detect(server);
    }

    @Override
    public Optional<String> readHandshakeAddress(InboundConnection connection) {
        return internals.readHandshakeAddress(connection);
    }

    @Override
    public boolean rewriteHandshakeAddress(InboundConnection connection, String newAddress) {
        return internals.rewriteHandshakeAddress(connection, newAddress);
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
        Optional<Channel> channel = internals.getClientChannel(player);
        return channel.filter(ch -> internals.injectBeforeHandler(ch, handlerName, channelHandler)).isPresent();
    }

    @Override
    public boolean injectBackendHandler(ServerConnection serverConnection, String handlerName, Object channelHandler) {
        Optional<Channel> channel = internals.getBackendChannel(serverConnection);
        return channel.filter(ch -> internals.injectBeforeHandler(ch, handlerName, channelHandler)).isPresent();
    }

    @Override
    public boolean removeHandler(Player player, String handlerName) {
        Optional<Channel> channel = internals.getClientChannel(player);
        return channel.filter(ch -> internals.removeHandler(ch, handlerName)).isPresent();
    }

    @Override
    public boolean sendResetSignal(Player player, FmlVersion clientFmlVersion) {
        if (player == null || !clientFmlVersion.isForge()) {
            return false;
        }
        Optional<Channel> channelOpt = internals.getClientChannel(player);
        if (channelOpt.isEmpty()) {
            return false;
        }
        Channel channel = channelOpt.get();
        if (!channel.isActive()) {
            return false;
        }
        byte[] resetPayload = LoginWrapperPacket.createResetPacket().toByteArray();
        // Send reset signal on fml:loginwrapper via Velocity's plugin message API when available;
        // Netty pipeline handler coordinates state transition for active switch sessions.
        channel.eventLoop().execute(() -> {
            // Reserved for packet-level reset dispatch once backend handshake is armed.
            channel.attr(RESET_PAYLOAD_KEY).set(resetPayload);
        });
        return true;
    }

    public static final io.netty.util.AttributeKey<byte[]> RESET_PAYLOAD_KEY =
            io.netty.util.AttributeKey.valueOf("legate:reset_payload");

    @Override
    public boolean prepareServerSwitch(Player player, RegisteredServer target, SwitchPlan plan, SessionBridge bridge) {
        if (plan == SwitchPlan.FORGE_TO_FORGE_RESET) {
            bridge.debug("Prepared Forge->Forge reset switch for {} -> {}", player.getUsername(), target.getServerInfo().getName());
            return true;
        }
        if (plan == SwitchPlan.FORGE_TO_VANILLA) {
            bridge.debug("Prepared Forge->Vanilla transition for {} -> {}", player.getUsername(), target.getServerInfo().getName());
            return true;
        }
        if (plan == SwitchPlan.VANILLA_TO_FORGE) {
            bridge.debug("Prepared Vanilla->Forge replay transition for {} -> {}", player.getUsername(), target.getServerInfo().getName());
            return true;
        }
        return true;
    }

    @Override
    public AdapterDiagnostics diagnostics(ProxyServer server) {
        ProxyVersion ver = server.getVersion();
        List<String> notes = new ArrayList<>();
        if (!capabilities.supportsModernForge()) {
            notes.add("Missing core handshake/pipeline reflection hooks; check Velocity build compatibility.");
        }
        if (!capabilities.canRewriteHandshakeAddress()) {
            notes.add("Handshake serverAddress rewrite hook unavailable; read-only marker detection active.");
        }
        addAdditionalNotes(notes);
        return new AdapterDiagnostics(
                flavor(),
                ver.getName(),
                ver.getVersion(),
                ver.getVendor(),
                getClass().getName(),
                capabilities(),
                notes
        );
    }

    protected void addAdditionalNotes(List<String> notes) {
        // Subclasses (e.g., Velocity-CTD) can append fork-specific diagnostics.
    }
}
