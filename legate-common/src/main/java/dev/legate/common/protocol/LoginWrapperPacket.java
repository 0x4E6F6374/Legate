package dev.legate.common.protocol;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;

/**
 * Codec for Forge's {@code fml:loginwrapper} login plugin payload.
 *
 * <p>Wire format:
 * <pre>
 *   channel (MC UTF-8 string, VarInt length prefix)
 *   payloadLength (VarInt)
 *   payload (byte[payloadLength])
 * </pre>
 */
public final class LoginWrapperPacket {
    public static final String LOGIN_WRAPPER_CHANNEL = "fml:loginwrapper";
    public static final String HANDSHAKE_CHANNEL = "fml:handshake";
    public static final String VELOCITY_FORWARDING_CHANNEL = "velocity:player_info";
    public static final int DEFAULT_MAX_BYTES = 2 * 1024 * 1024; // 2 MiB
    private static final int MAX_STRING_BYTES = 32767;

    private final String channel;
    private final byte[] payload;

    public LoginWrapperPacket(String channel, byte[] payload) {
        this.channel = Objects.requireNonNull(channel, "channel");
        this.payload = Objects.requireNonNull(payload, "payload").clone();
    }

    public String channel() {
        return channel;
    }

    public byte[] payload() {
        return payload.clone();
    }

    public int payloadLength() {
        return payload.length;
    }

    public boolean isHandshakeChannel() {
        return HANDSHAKE_CHANNEL.equals(channel);
    }

    /**
     * Extracts the leading {@link FmlHandshakeType} discriminator byte/VarInt if this packet
     * targets {@code fml:handshake} and has at least 1 byte of payload.
     */
    public FmlHandshakeType handshakeType() {
        if (!isHandshakeChannel() || payload.length == 0) {
            return FmlHandshakeType.UNKNOWN;
        }
        ByteBuf buf = Unpooled.wrappedBuffer(payload);
        try {
            int id = readVarInt(buf);
            return FmlHandshakeType.fromId(id);
        } catch (IllegalArgumentException e) {
            return FmlHandshakeType.UNKNOWN;
        } finally {
            buf.release();
        }
    }

    public static LoginWrapperPacket decode(ByteBuf buf, int maxBytes) {
        Objects.requireNonNull(buf, "buf");
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("maxBytes must be positive: " + maxBytes);
        }

        String channel = readString(buf, MAX_STRING_BYTES);
        int length = readVarInt(buf);
        if (length < 0) {
            throw new IllegalArgumentException("Negative loginwrapper payload length: " + length);
        }
        if (length > maxBytes) {
            throw new IllegalArgumentException(
                    "loginwrapper payload exceeds maxBytes (" + length + " > " + maxBytes + ")");
        }
        if (buf.readableBytes() < length) {
            throw new IllegalArgumentException(
                    "Truncated loginwrapper payload: expected " + length + " bytes, got " + buf.readableBytes());
        }

        byte[] data = new byte[length];
        buf.readBytes(data);
        return new LoginWrapperPacket(channel, data);
    }

    public static LoginWrapperPacket decode(byte[] raw, int maxBytes) {
        ByteBuf buf = Unpooled.wrappedBuffer(raw);
        try {
            return decode(buf, maxBytes);
        } finally {
            buf.release();
        }
    }

    public void encode(ByteBuf out) {
        Objects.requireNonNull(out, "out");
        writeString(out, channel);
        writeVarInt(out, payload.length);
        out.writeBytes(payload);
    }

    public byte[] toByteArray() {
        ByteBuf buf = Unpooled.buffer(channel.length() + payload.length + 10);
        try {
            encode(buf);
            byte[] out = new byte[buf.readableBytes()];
            buf.readBytes(out);
            return out;
        } finally {
            buf.release();
        }
    }

    public static LoginWrapperPacket createResetPacket() {
        ByteBuf payload = Unpooled.buffer(1);
        try {
            writeVarInt(payload, FmlHandshakeType.S2C_RESET.id());
            byte[] bytes = new byte[payload.readableBytes()];
            payload.readBytes(bytes);
            return new LoginWrapperPacket(HANDSHAKE_CHANNEL, bytes);
        } finally {
            payload.release();
        }
    }

    public static int readVarInt(ByteBuf buf) {
        int numRead = 0;
        int result = 0;
        byte read;
        do {
            if (!buf.isReadable()) {
                throw new IllegalArgumentException("Truncated VarInt");
            }
            read = buf.readByte();
            int value = (read & 0x7F);
            result |= (value << (7 * numRead));
            numRead++;
            if (numRead > 5) {
                throw new IllegalArgumentException("VarInt is too big");
            }
        } while ((read & 0x80) != 0);
        return result;
    }

    public static void writeVarInt(ByteBuf buf, int value) {
        int v = value;
        do {
            byte temp = (byte) (v & 0x7F);
            v >>>= 7;
            if (v != 0) {
                temp |= (byte) 0x80;
            }
            buf.writeByte(temp);
        } while (v != 0);
    }

    private static String readString(ByteBuf buf, int maxUtf8Bytes) {
        int length = readVarInt(buf);
        if (length < 0 || length > maxUtf8Bytes) {
            throw new IllegalArgumentException("Invalid UTF-8 string byte length: " + length);
        }
        if (buf.readableBytes() < length) {
            throw new IllegalArgumentException("Truncated UTF-8 string");
        }
        byte[] bytes = new byte[length];
        buf.readBytes(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static void writeString(ByteBuf buf, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        writeVarInt(buf, bytes.length);
        buf.writeBytes(bytes);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof LoginWrapperPacket that)) {
            return false;
        }
        return channel.equals(that.channel) && Arrays.equals(payload, that.payload);
    }

    @Override
    public int hashCode() {
        return 31 * channel.hashCode() + Arrays.hashCode(payload);
    }

    @Override
    public String toString() {
        return "LoginWrapperPacket{channel='" + channel + "', type=" + handshakeType()
                + ", payloadLength=" + payload.length + '}';
    }
}
