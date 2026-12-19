package dev.legate.common;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.legate.common.protocol.FmlHandshakeType;
import dev.legate.common.protocol.LoginWrapperPacket;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

class LoginWrapperPacketTest {
    @Test
    void roundTripsHandshakePacket() {
        byte[] payload = new byte[] {1, 2, 3, 4, 5};
        LoginWrapperPacket original = new LoginWrapperPacket(LoginWrapperPacket.HANDSHAKE_CHANNEL, payload);
        byte[] encoded = original.toByteArray();

        LoginWrapperPacket decoded = LoginWrapperPacket.decode(encoded, 1024);
        assertEquals(LoginWrapperPacket.HANDSHAKE_CHANNEL, decoded.channel());
        assertEquals(FmlHandshakeType.S2C_MOD_LIST, decoded.handshakeType());
        assertArrayEquals(payload, decoded.payload());
    }

    @Test
    void createsValidResetPacket() {
        LoginWrapperPacket reset = LoginWrapperPacket.createResetPacket();
        LoginWrapperPacket decoded = LoginWrapperPacket.decode(reset.toByteArray(), 64);
        assertEquals(FmlHandshakeType.S2C_RESET, decoded.handshakeType());
    }

    @Test
    void rejectsOversizedPayload() {
        LoginWrapperPacket packet = new LoginWrapperPacket(LoginWrapperPacket.HANDSHAKE_CHANNEL, new byte[128]);
        byte[] encoded = packet.toByteArray();
        assertThrows(IllegalArgumentException.class, () -> LoginWrapperPacket.decode(encoded, 32));
    }

    @Test
    void rejectsTruncatedPayload() {
        ByteBuf buf = Unpooled.buffer();
        LoginWrapperPacket.writeVarInt(buf, LoginWrapperPacket.HANDSHAKE_CHANNEL.length());
        buf.writeBytes(LoginWrapperPacket.HANDSHAKE_CHANNEL.getBytes());
        LoginWrapperPacket.writeVarInt(buf, 50);
        buf.writeBytes(new byte[] {1, 2, 3});
        try {
            assertThrows(IllegalArgumentException.class, () -> LoginWrapperPacket.decode(buf, 1024));
        } finally {
            buf.release();
        }
    }
}
