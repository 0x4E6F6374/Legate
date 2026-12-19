package dev.legate.plugin.switchflow;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import dev.legate.common.config.LegateConfig;
import dev.legate.common.protocol.FmlVersion;
import dev.legate.common.protocol.ServerFlavor;
import dev.legate.common.session.ConnectionContext;
import dev.legate.common.session.SwitchPlan;
import dev.legate.common.spi.PlatformAdapter;
import dev.legate.common.spi.SessionBridge;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import net.kyori.adventure.text.minimessage.MiniMessage;

/**
 * Orchestrates initial Forge login, {@code Forge <-> Forge} resets, and {@code Forge <-> Vanilla}
 * transitions with timeout protection.
 */
public final class SwitchOrchestrator {
    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final ProxyServer server;
    private final Object plugin;
    private final PlatformAdapter adapter;
    private final Supplier<LegateConfig> configSupplier;
    private final SessionBridge bridge;
    private final Map<String, ServerFlavor> knownServerFlavors = new ConcurrentHashMap<>();

    public SwitchOrchestrator(
            ProxyServer server,
            Object plugin,
            PlatformAdapter adapter,
            Supplier<LegateConfig> configSupplier,
            SessionBridge bridge
    ) {
        this.server = server;
        this.plugin = plugin;
        this.adapter = adapter;
        this.configSupplier = configSupplier;
        this.bridge = bridge;
    }

    public ServerFlavor knownFlavorOf(String serverName) {
        if (serverName == null) {
            return ServerFlavor.UNKNOWN;
        }
        return knownServerFlavors.getOrDefault(serverName, ServerFlavor.UNKNOWN);
    }

    public void recordServerFlavor(String serverName, ServerFlavor flavor) {
        if (serverName != null && flavor != null && flavor != ServerFlavor.UNKNOWN) {
            knownServerFlavors.put(serverName, flavor);
        }
    }

    public SwitchPlan planSwitch(Player player, ConnectionContext context, RegisteredServer target) {
        String targetName = target.getServerInfo().getName();
        boolean hasCurrent = !context.currentServerName().isEmpty();
        ServerFlavor targetFlavor = resolveTargetFlavor(targetName, context.clientFmlVersion());

        SwitchPlan plan = SwitchPlan.decide(
                context.clientFmlVersion(),
                context.currentServerFlavor(),
                targetFlavor,
                targetName,
                hasCurrent,
                configSupplier.get()
        );

        bridge.debug("Planned switch for {} ({}): {} -> {} [current={}, target={}, plan={}]",
                player.getUsername(),
                context.clientFmlVersion(),
                context.currentServerName(),
                targetName,
                context.currentServerFlavor(),
                targetFlavor,
                plan);
        return plan;
    }

    public void executePreConnect(Player player, ConnectionContext context, RegisteredServer target, SwitchPlan plan) {
        String targetName = target.getServerInfo().getName();
        context.setTargetServerName(targetName);

        if (plan == SwitchPlan.PASSTHROUGH) {
            return;
        }

        LegateConfig config = configSupplier.get();
        if (plan == SwitchPlan.INITIAL_FORGE_LOGIN) {
            context.setSwitchState(ConnectionContext.SwitchState.NEGOTIATING_LOGIN);
            adapter.prepareServerSwitch(player, target, plan, bridge);
            scheduleTimeoutCheck(player, context, targetName, config.handshakeTimeoutMs(),
                    ConnectionContext.SwitchState.NEGOTIATING_LOGIN, config.messages().timeout());
            return;
        }

        if (plan == SwitchPlan.FORGE_TO_FORGE_RESET) {
            context.setSwitchState(ConnectionContext.SwitchState.RESETTING_CLIENT);
            bridge.onResetTriggered(context, targetName, plan);
            boolean prepared = adapter.prepareServerSwitch(player, target, plan, bridge);
            boolean resetSent = prepared && adapter.sendResetSignal(player, context.clientFmlVersion());
            if (!resetSent) {
                bridge.onResetFailed(context, targetName, new IllegalStateException("Adapter could not trigger reset"));
                context.setSwitchState(ConnectionContext.SwitchState.FAILED);
                return;
            }
            scheduleTimeoutCheck(player, context, targetName, config.resetTimeoutMs(),
                    ConnectionContext.SwitchState.RESETTING_CLIENT, config.messages().resetFailed());
            return;
        }

        context.setSwitchState(ConnectionContext.SwitchState.SWITCHING_SERVER);
        adapter.prepareServerSwitch(player, target, plan, bridge);
    }

    public void onServerConnected(ConnectionContext context, String serverName) {
        context.setCurrentServerName(serverName);
        ServerFlavor flavor = knownFlavorOf(serverName);
        if (flavor == ServerFlavor.UNKNOWN) {
            LegateConfig config = configSupplier.get();
            if (config.isExcluded(serverName)) {
                flavor = ServerFlavor.VANILLA;
            } else if (config.isForcedForge(serverName) || context.clientFmlVersion().isForge()) {
                flavor = ServerFlavor.fromFmlVersion(context.clientFmlVersion());
            } else {
                flavor = ServerFlavor.VANILLA;
            }
        }
        context.setCurrentServerFlavor(flavor);
        if (context.switchState() == ConnectionContext.SwitchState.RESETTING_CLIENT) {
            bridge.onResetCompleted(context, serverName);
        }
        context.resetTransientSwitchState();
    }

    private ServerFlavor resolveTargetFlavor(String targetName, FmlVersion clientFml) {
        LegateConfig config = configSupplier.get();
        if (config.isExcluded(targetName)) {
            return ServerFlavor.VANILLA;
        }
        if (config.isForcedForge(targetName)) {
            return clientFml.isForge() ? ServerFlavor.fromFmlVersion(clientFml) : ServerFlavor.FML3;
        }
        return knownFlavorOf(targetName);
    }

    private void scheduleTimeoutCheck(
            Player player,
            ConnectionContext context,
            String targetName,
            long timeoutMs,
            ConnectionContext.SwitchState expectedState,
            String timeoutMessage
    ) {
        long scheduledAt = context.stateUpdatedAtMillis();
        server.getScheduler()
                .buildTask(plugin, () -> {
                    if (context.switchState() == expectedState
                            && context.stateUpdatedAtMillis() == scheduledAt
                            && targetName.equals(context.targetServerName())) {
                        bridge.debug("Switch/handshake timeout for {} targeting {} in state {}",
                                player.getUsername(), targetName, expectedState);
                        context.setSwitchState(ConnectionContext.SwitchState.FAILED);
                        player.sendMessage(MINI_MESSAGE.deserialize(timeoutMessage));
                    }
                })
                .delay(timeoutMs, TimeUnit.MILLISECONDS)
                .schedule();
    }
}
