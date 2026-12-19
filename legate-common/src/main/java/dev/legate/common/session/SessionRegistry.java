package dev.legate.common.session;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe registry of active {@link ConnectionContext} instances keyed by player UUID.
 */
public final class SessionRegistry {
    private final Map<UUID, ConnectionContext> sessions = new ConcurrentHashMap<>();

    public ConnectionContext getOrCreate(UUID playerId, String username, int protocolVersion) {
        return sessions.computeIfAbsent(playerId, id -> new ConnectionContext(id, username, protocolVersion));
    }

    public Optional<ConnectionContext> find(UUID playerId) {
        return Optional.ofNullable(sessions.get(playerId));
    }

    public Optional<ConnectionContext> findByName(String username) {
        if (username == null) {
            return Optional.empty();
        }
        return sessions.values().stream()
                .filter(ctx -> ctx.username().equalsIgnoreCase(username))
                .findFirst();
    }

    public void remove(UUID playerId) {
        ConnectionContext removed = sessions.remove(playerId);
        if (removed != null) {
            removed.destroy();
        }
    }

    public int size() {
        return sessions.size();
    }

    public Collection<ConnectionContext> all() {
        return sessions.values();
    }

    public void clear() {
        sessions.values().forEach(ConnectionContext::destroy);
        sessions.clear();
    }
}
