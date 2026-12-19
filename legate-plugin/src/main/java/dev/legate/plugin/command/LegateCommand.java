package dev.legate.plugin.command;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.ProxyServer;
import dev.legate.common.config.LegateConfig;
import dev.legate.common.session.ConnectionContext;
import dev.legate.common.session.SessionRegistry;
import dev.legate.common.spi.AdapterDiagnostics;
import dev.legate.plugin.LegatePlugin;
import dev.legate.plugin.compat.PluginCompatDetector;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;
import net.kyori.adventure.text.minimessage.MiniMessage;

/**
 * Administrative command {@code /legate <status|reload|debug|player>}.
 */
public final class LegateCommand implements SimpleCommand {
    public static final String PERMISSION = "legate.admin";
    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final LegatePlugin plugin;
    private final ProxyServer server;
    private final SessionRegistry sessions;

    public LegateCommand(LegatePlugin plugin, ProxyServer server, SessionRegistry sessions) {
        this.plugin = plugin;
        this.server = server;
        this.sessions = sessions;
    }

    @Override
    public boolean hasPermission(Invocation invocation) {
        return invocation.source().hasPermission(PERMISSION);
    }

    @Override
    public void execute(Invocation invocation) {
        CommandSource source = invocation.source();
        String[] args = invocation.arguments();
        if (args.length == 0) {
            sendUsage(source);
            return;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "status" -> handleStatus(source);
            case "reload" -> handleReload(source);
            case "debug" -> handleDebug(source, args);
            case "player" -> handlePlayer(source, args);
            default -> sendUsage(source);
        }
    }

    @Override
    public List<String> suggest(Invocation invocation) {
        String[] args = invocation.arguments();
        if (args.length <= 1) {
            String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return Stream.of("status", "reload", "debug", "player")
                    .filter(s -> s.startsWith(prefix))
                    .toList();
        }
        if (args.length == 2 && "debug".equalsIgnoreCase(args[0])) {
            return List.of("on", "off");
        }
        if (args.length == 2 && "player".equalsIgnoreCase(args[0])) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return server.getAllPlayers().stream()
                    .map(p -> p.getUsername())
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(prefix))
                    .toList();
        }
        return List.of();
    }

    private void handleStatus(CommandSource source) {
        AdapterDiagnostics diag = plugin.adapter().diagnostics(server);
        PluginCompatDetector compat = plugin.compat();
        LegateConfig cfg = plugin.config();

        source.sendMessage(MINI_MESSAGE.deserialize("<gold><bold>Legate Status</bold></gold>"));
        source.sendMessage(MINI_MESSAGE.deserialize("<gray>Platform:</gray> <white>" + diag.flavor().displayName()
                + "</white> <gray>(" + diag.proxyName() + " " + diag.proxyVersion() + " / " + diag.proxyVendor() + ")</gray>"));
        source.sendMessage(MINI_MESSAGE.deserialize("<gray>Adapter:</gray> <white>" + diag.adapterClass() + "</white>"));
        source.sendMessage(MINI_MESSAGE.deserialize("<gray>Capabilities:</gray> "
                + "<white>clientPipe=" + diag.capabilities().canInjectClientPipeline()
                + ", backendPipe=" + diag.capabilities().canInjectBackendPipeline()
                + ", handshakeRead=" + diag.capabilities().canReadHandshakeAddress()
                + ", handshakeWrite=" + diag.capabilities().canRewriteHandshakeAddress()
                + ", playReset=" + diag.capabilities().canTriggerPlayReset() + "</white>"));
        source.sendMessage(MINI_MESSAGE.deserialize("<gray>Active sessions:</gray> <white>" + sessions.size() + "</white>"
                + " <gray>| Debug:</gray> <white>" + cfg.debug() + "</white>"
                + " <gray>| Compat:</gray> <white>" + compat.summary() + "</white>"));
        for (String note : diag.notes()) {
            source.sendMessage(MINI_MESSAGE.deserialize("<yellow>• " + note + "</yellow>"));
        }
    }

    private void handleReload(CommandSource source) {
        plugin.reloadConfig();
        source.sendMessage(MINI_MESSAGE.deserialize(plugin.config().messages().reloaded()));
    }

    private void handleDebug(CommandSource source, String[] args) {
        boolean next;
        if (args.length >= 2) {
            if ("on".equalsIgnoreCase(args[1])) {
                next = true;
            } else if ("off".equalsIgnoreCase(args[1])) {
                next = false;
            } else {
                source.sendMessage(MINI_MESSAGE.deserialize("<red>用法: /legate debug [on|off]</red>"));
                return;
            }
        } else {
            next = !plugin.config().debug();
        }
        plugin.setDebug(next);
        source.sendMessage(MINI_MESSAGE.deserialize("<green>Legate debug mode set to: <white>" + next + "</white></green>"));
    }

    private void handlePlayer(CommandSource source, String[] args) {
        if (args.length < 2) {
            source.sendMessage(MINI_MESSAGE.deserialize("<red>用法: /legate player <name></red>"));
            return;
        }
        Optional<ConnectionContext> ctxOpt = sessions.findByName(args[1]);
        if (ctxOpt.isEmpty()) {
            source.sendMessage(MINI_MESSAGE.deserialize("<red>未找到玩家会话: " + args[1] + "</red>"));
            return;
        }
        ConnectionContext ctx = ctxOpt.get();
        source.sendMessage(MINI_MESSAGE.deserialize("<gold>Player:</gold> <white>" + ctx.username()
                + "</white> <gray>(proto=" + ctx.protocolVersion() + ")</gray>"));
        source.sendMessage(MINI_MESSAGE.deserialize("<gray>Client FML:</gray> <white>" + ctx.clientFmlVersion()
                + "</white> <gray>| Current:</gray> <white>" + ctx.currentServerName()
                + " [" + ctx.currentServerFlavor() + "]</white>"));
        source.sendMessage(MINI_MESSAGE.deserialize("<gray>State:</gray> <white>" + ctx.switchState()
                + "</white> <gray>| Target:</gray> <white>" + ctx.targetServerName()
                + "</white> <gray>| TxIDs:</gray> <white>" + ctx.transactionIds().activeMappings() + "</white>"));
    }

    private void sendUsage(CommandSource source) {
        source.sendMessage(MINI_MESSAGE.deserialize("<gray>用法: /legate <status|reload|debug [on|off]|player <name>></gray>"));
    }
}
