package dev.legate.common;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.legate.common.protocol.LoginPluginCodec;
import dev.legate.common.protocol.LoginWrapperPacket;
import io.netty.buffer.ByteBuf;
import org.junit.jupiter.api.Test;

class LoginPluginCodecTest {
    @Test
    void roundTripsLoginPluginRequest() {
        byte[] payload = new byte[] {10, 20, 30};
        ByteBuf buf = LoginPluginCodec.encodeRequest(42, LoginWrapperPacket.LOGIN_WRAPPER_CHANNEL, payload);
        try {
            int readerBefore = buf.readerIndex();
            var req = LoginPluginCodec.peekRequest(buf, 1024);
            assertEquals(readerBefore, buf.readerIndex());
            assertNotNull(req);
            assertEquals(42, req.messageId());
            assertEquals(LoginWrapperPacket.LOGIN_WRAPPER_CHANNEL, req.channel());
            assertTrue(req.isFmlLoginWrapper());
            assertArrayEquals(payload, req.data());
        } finally {
            buf.release();
        }
    }

    @Test
    void roundTripsLoginPluginResponse() {
        byte[] payload = new byte[] {1, 2, 3, 4};
        ByteBuf okBuf = LoginPluginCodec.encodeResponse(7, true, payload);
        ByteBuf emptyBuf = LoginPluginCodec.encodeResponse(8, false, new byte[0]);
        try {
            var ok = LoginPluginCodec.peekResponse(okBuf, 1024);
            assertNotNull(ok);
            assertEquals(7, ok.messageId());
            assertTrue(ok.successful());
            assertArrayEquals(payload, ok.data());

            var empty = LoginPluginCodec.peekResponse(emptyBuf, 1024);
            assertNotNull(empty);
            assertEquals(8, empty.messageId());
            assertFalse(empty.successful());
            assertEquals(0, empty.data().length);
        } finally {
            okBuf.release();
            emptyBuf.release();
        }
    }
}
