package dev.legate.common.protocol;

import java.util.Map;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Isolates {@code LoginPluginMessage} transaction IDs between Velocity modern forwarding
 * ({@code velocity:player_info}) and Forge {@code fml:loginwrapper} handshakes.
 *
 * <p>Proxy-generated IDs for Forge packets are allocated from a dedicated high range so they
 * never collide with Velocity's own forwarding request IDs.
 */
public final class TransactionIdAllocator {
    public static final int FORGE_ID_BASE = 0x4C47_0000; // "LG\0\0"
    public static final int FORGE_ID_LIMIT = 0x4C47_FFFF;

    private final AtomicInteger counter = new AtomicInteger(FORGE_ID_BASE);
    private final Map<Integer, Integer> proxyToBackend = new ConcurrentHashMap<>();
    private final Map<Integer, Integer> backendToProxy = new ConcurrentHashMap<>();

    public int allocateForBackendId(int backendId) {
        Integer existing = backendToProxy.get(backendId);
        if (existing != null) {
            return existing;
        }
        int proxyId = nextId();
        Integer raced = backendToProxy.putIfAbsent(backendId, proxyId);
        if (raced != null) {
            return raced;
        }
        proxyToBackend.put(proxyId, backendId);
        return proxyId;
    }

    public OptionalInt resolveBackendId(int proxyId) {
        Integer backendId = proxyToBackend.get(proxyId);
        return backendId == null ? OptionalInt.empty() : OptionalInt.of(backendId);
    }

    public OptionalInt consumeBackendId(int proxyId) {
        Integer backendId = proxyToBackend.remove(proxyId);
        if (backendId == null) {
            return OptionalInt.empty();
        }
        backendToProxy.remove(backendId, proxyId);
        return OptionalInt.of(backendId);
    }

    public boolean isForgeTransactionId(int transactionId) {
        return transactionId >= FORGE_ID_BASE && transactionId <= FORGE_ID_LIMIT;
    }

    public int activeMappings() {
        return proxyToBackend.size();
    }

    public void clear() {
        proxyToBackend.clear();
        backendToProxy.clear();
    }

    private int nextId() {
        while (true) {
            int current = counter.get();
            int next = (current >= FORGE_ID_LIMIT) ? FORGE_ID_BASE : current + 1;
            if (counter.compareAndSet(current, next)) {
                return current;
            }
        }
    }
}
