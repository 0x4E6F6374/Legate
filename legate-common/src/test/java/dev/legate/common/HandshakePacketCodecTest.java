package dev.legate.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.legate.common.protocol.FmlVersion;
import dev.legate.common.protocol.HandshakePacketCodec;
import io.netty.buffer.ByteBuf;
import org.junit.jupiter.api.Test;

class HandshakePacketCodecTest {
    @Test
    void peeksAndRewritesLoginHandshake() {
        var original = new HandshakePacketCodec.HandshakeData(763, "play.example.com", 25565, 2);
        ByteBuf buf = HandshakePacketCodec.encode(original);
        try {
            int readerBefore = buf.readerIndex();
            var peeked = HandshakePacketCodec.peek(buf);
            assertEquals(readerBefore, buf.readerIndex());
            assertNotNull(peeked);
            assertEquals(763, peeked.protocolVersion());
            assertEquals("play.example.com", peeked.serverAddress());
            assertEquals(25565, peeked.serverPort());
            assertEquals(2, peeked.nextState());

            ByteBuf rewritten = HandshakePacketCodec.rewriteAddressIfNeeded(buf, FmlVersion.FML3);
            assertNotNull(rewritten);
            try {
                var after = HandshakePacketCodec.peek(rewritten);
                assertNotNull(after);
                assertEquals("play.example.com\0FML3\0", after.serverAddress());
                assertEquals(763, after.protocolVersion());
                assertEquals(25565, after.serverPort());
                assertEquals(2, after.nextState());
                // Idempotent second call returns null
                assertNull(HandshakePacketCodec.rewriteAddressIfNeeded(rewritten, FmlVersion.FML3));
            } finally {
                rewritten.release();
            }
        } finally {
            buf.release();
        }
    }

    @Test
    void ignoresStatusHandshake() {
        var status = new HandshakePacketCodec.HandshakeData(763, "play.example.com", 25565, 1);
        ByteBuf buf = HandshakePacketCodec.encode(status);
        try {
            assertNull(HandshakePacketCodec.rewriteAddressIfNeeded(buf, FmlVersion.FML3));
        } finally {
            buf.release();
        }
    }
}
