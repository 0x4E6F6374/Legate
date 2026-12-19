package dev.legate.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.legate.common.protocol.TransactionIdAllocator;
import org.junit.jupiter.api.Test;

class TransactionIdAllocatorTest {
    @Test
    void isolatesAndReusesMappings() {
        TransactionIdAllocator allocator = new TransactionIdAllocator();
        int proxyA1 = allocator.allocateForBackendId(1);
        int proxyA2 = allocator.allocateForBackendId(1);
        int proxyB = allocator.allocateForBackendId(2);

        assertEquals(proxyA1, proxyA2);
        assertNotEquals(proxyA1, proxyB);
        assertTrue(allocator.isForgeTransactionId(proxyA1));
        assertTrue(allocator.isForgeTransactionId(proxyB));
        assertFalse(allocator.isForgeTransactionId(1));
        assertEquals(2, allocator.activeMappings());

        assertEquals(1, allocator.consumeBackendId(proxyA1).orElse(-1));
        assertEquals(1, allocator.activeMappings());
        assertTrue(allocator.consumeBackendId(proxyA1).isEmpty());

        allocator.clear();
        assertEquals(0, allocator.activeMappings());
    }
}
