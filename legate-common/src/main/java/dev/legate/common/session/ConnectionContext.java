package dev.legate.common.session;

import dev.legate.common.protocol.FmlVersion;
import dev.legate.common.protocol.HandshakeReplayCache;
import dev.legate.common.protocol.ServerFlavor;
import dev.legate.common.protocol.TransactionIdAllocator;
import java.util.Objects;
import java.util.UUID;

/**
 * Per-player session state tracked across initial login and server switches.
 */
public final class ConnectionContext {
    public enum SwitchState {
        IDLE,
        NEGOTIATING_LOGIN,
        RESETTING_CLIENT,
        SWITCHING_SERVER,
        FAILED
    }

    private final UUID playerId;
    private final String username;
    private final int protocolVersion;
    private final TransactionIdAllocator transactionIds = new TransactionIdAllocator();
    private final HandshakeReplayCache replayCache = new HandshakeReplayCache();

    private volatile FmlVersion clientFmlVersion = FmlVersion.NONE;
    private volatile ServerFlavor currentServerFlavor = ServerFlavor.UNKNOWN;
    private volatile String currentServerName = "";
    private volatile String targetServerName = "";
    private volatile SwitchState switchState = SwitchState.IDLE;
    private volatile boolean everConnectedToForge = false;
    private volatile long stateUpdatedAtMillis = System.currentTimeMillis();

    public ConnectionContext(UUID playerId, String username, int protocolVersion) {
        this.playerId = Objects.requireNonNull(playerId, "playerId");
        this.username = Objects.requireNonNull(username, "username");
        this.protocolVersion = protocolVersion;
    }

    public UUID playerId() {
        return playerId;
    }

    public String username() {
        return username;
    }

    public int protocolVersion() {
        return protocolVersion;
    }

    public TransactionIdAllocator transactionIds() {
        return transactionIds;
    }

    public HandshakeReplayCache replayCache() {
        return replayCache;
    }

    public FmlVersion clientFmlVersion() {
        return clientFmlVersion;
    }

    public void setClientFmlVersion(FmlVersion clientFmlVersion) {
        this.clientFmlVersion = Objects.requireNonNull(clientFmlVersion, "clientFmlVersion");
        if (clientFmlVersion.isForge()) {
            this.everConnectedToForge = true;
        }
    }

    public ServerFlavor currentServerFlavor() {
        return currentServerFlavor;
    }

    public void setCurrentServerFlavor(ServerFlavor flavor) {
        this.currentServerFlavor = Objects.requireNonNull(flavor, "flavor");
        if (flavor.isForge()) {
            this.everConnectedToForge = true;
        }
    }

    public String currentServerName() {
        return currentServerName;
    }

    public void setCurrentServerName(String currentServerName) {
        this.currentServerName = currentServerName == null ? "" : currentServerName;
    }

    public String targetServerName() {
        return targetServerName;
    }

    public void setTargetServerName(String targetServerName) {
        this.targetServerName = targetServerName == null ? "" : targetServerName;
    }

    public SwitchState switchState() {
        return switchState;
    }

    public void setSwitchState(SwitchState switchState) {
        this.switchState = Objects.requireNonNull(switchState, "switchState");
        this.stateUpdatedAtMillis = System.currentTimeMillis();
    }

    public long stateUpdatedAtMillis() {
        return stateUpdatedAtMillis;
    }

    public boolean everConnectedToForge() {
        return everConnectedToForge;
    }

    public void resetTransientSwitchState() {
        transactionIds.clear();
        replayCache.clearSwitchTransientState();
        targetServerName = "";
        switchState = SwitchState.IDLE;
        stateUpdatedAtMillis = System.currentTimeMillis();
    }

    public void destroy() {
        transactionIds.clear();
        replayCache.clearAll();
        switchState = SwitchState.IDLE;
    }
}
