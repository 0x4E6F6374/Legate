package dev.legate.common.protocol;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Caches minimal client-originated Forge handshake metadata needed when replaying or resetting
 * sessions during server switches (e.g., {@code Vanilla -> Forge} or {@code Forge -> Forge}).
 */
public final class HandshakeReplayCache {
    private volatile String originalRawAddress = "";
    private volatile FmlVersion clientFmlVersion = FmlVersion.NONE;
    private volatile byte[] lastModListReply = null;
    private final List<String> registeredChannels = Collections.synchronizedList(new ArrayList<>());

    public void recordClientHandshake(String rawAddress, FmlVersion fmlVersion) {
        this.originalRawAddress = Objects.requireNonNull(rawAddress, "rawAddress");
        this.clientFmlVersion = Objects.requireNonNull(fmlVersion, "fmlVersion");
    }

    public String originalRawAddress() {
        return originalRawAddress;
    }

    public FmlVersion clientFmlVersion() {
        return clientFmlVersion;
    }

    public void recordModListReply(byte[] payload) {
        this.lastModListReply = payload == null ? null : payload.clone();
    }

    public byte[] lastModListReply() {
        byte[] copy = lastModListReply;
        return copy == null ? null : copy.clone();
    }

    public void addRegisteredChannel(String channel) {
        if (channel != null && !channel.isEmpty() && !registeredChannels.contains(channel)) {
            registeredChannels.add(channel);
        }
    }

    public List<String> registeredChannels() {
        synchronized (registeredChannels) {
            return List.copyOf(registeredChannels);
        }
    }

    public void clearSwitchTransientState() {
        registeredChannels.clear();
    }

    public void clearAll() {
        originalRawAddress = "";
        clientFmlVersion = FmlVersion.NONE;
        lastModListReply = null;
        registeredChannels.clear();
    }
}
