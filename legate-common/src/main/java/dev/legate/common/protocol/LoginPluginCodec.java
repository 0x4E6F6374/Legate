package dev.legate.common.protocol;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.nio.charset.StandardCharsets;

/**
 * Raw {@code ByteBuf} codec for Minecraft LOGIN-state plugin messaging packets:
 * <ul>
 *   <li>S-&gt;C {@code LoginPluginRequest} (ID {@code 0x04})</li>
 *   <li>C-&gt;S {@code LoginPluginResponse} (ID {@code 0x02})</li>
 * </ul>
 *
 * <p>Operates on decompressed frame buffers ({@code packetId + body}) to stay resilient against
 * Velocity 3.3–3.5 and Velocity-CTD internal packet class differences.
 */
public final class LoginPluginCodec {
    public static final int S2C_DISCONNECT_ID = 0x00;
    public static final int S2C_LOGIN_SUCCESS_ID = 0x02;
    public static final int S2C_LOGIN_PLUGIN_REQUEST_ID = 0x04;
    public static final int C2S_LOGIN_PLUGIN_RESPONSE_ID = 0x02;

    private LoginPluginCodec() {
    }

    public record RequestData(int messageId, String channel, byte[] data) {
        public boolean isFmlLoginWrapper() {
            return LoginWrapperPacket.LOGIN_WRAPPER_CHANNEL.equals(channel);
        }
    }

    public record ResponseData(int messageId, boolean successful, byte[] data) {
    }

    /**
     * Peeks the leading VarInt packet ID without advancing {@code readerIndex}.
     *
     * @return packet ID or {@code -1} if unreadable/invalid
     */
    public static int peekPacketId(ByteBuf buf) {
        if (buf == null || !buf.isReadable()) {
            return -1;
        }
        int saved = buf.readerIndex();
        try {
            return LoginWrapperPacket.readVarInt(buf);
        } catch (IllegalArgumentException ignored) {
            return -1;
        } finally {
            buf.readerIndex(saved);
        }
    }

    /**
     * Attempts to peek a S-&gt;C {@code LoginPluginRequest} (0x04) without modifying {@code readerIndex}.
     */
    public static RequestData peekRequest(ByteBuf buf, int maxBytes) {
        if (buf == null || !buf.isReadable()) {
            return null;
        }
        int saved = buf.readerIndex();
        try {
            int packetId = LoginWrapperPacket.readVarInt(buf);
            if (packetId != S2C_LOGIN_PLUGIN_REQUEST_ID) {
                return null;
            }
            int messageId = LoginWrapperPacket.readVarInt(buf);
            int chLen = LoginWrapperPacket.readVarInt(buf);
            if (chLen < 0 || chLen > 32767 || buf.readableBytes() < chLen) {
                return null;
            }
            byte[] chBytes = new byte[chLen];
            buf.readBytes(chBytes);
            String channel = new String(chBytes, StandardCharsets.UTF_8);

            int remaining = buf.readableBytes();
            if (remaining > maxBytes) {
                return null;
            }
            byte[] data = new byte[remaining];
            buf.readBytes(data);
            return new RequestData(messageId, channel, data);
        } catch (IllegalArgumentException ignored) {
            return null;
        } finally {
            buf.readerIndex(saved);
        }
    }

    /**
     * Attempts to peek a C-&gt;S {@code LoginPluginResponse} (0x02) without modifying {@code readerIndex}.
     */
    public static ResponseData peekResponse(ByteBuf buf, int maxBytes) {
        if (buf == null || !buf.isReadable()) {
            return null;
        }
        int saved = buf.readerIndex();
        try {
            int packetId = LoginWrapperPacket.readVarInt(buf);
            if (packetId != C2S_LOGIN_PLUGIN_RESPONSE_ID) {
                return null;
            }
            int messageId = LoginWrapperPacket.readVarInt(buf);
            if (!buf.isReadable()) {
                return null;
            }
            boolean successful = buf.readBoolean();
            byte[] data = new byte[0];
            if (successful) {
                int remaining = buf.readableBytes();
                if (remaining > maxBytes) {
                    return null;
                }
                data = new byte[remaining];
                buf.readBytes(data);
            }
            return new ResponseData(messageId, successful, data);
        } catch (IllegalArgumentException ignored) {
            return null;
        } finally {
            buf.readerIndex(saved);
        }
    }

    public static ByteBuf encodeRequest(int messageId, String channel, byte[] data) {
        byte[] chBytes = channel.getBytes(StandardCharsets.UTF_8);
        byte[] payload = data == null ? new byte[0] : data;
        ByteBuf out = Unpooled.buffer(chBytes.length + payload.length + 16);
        LoginWrapperPacket.writeVarInt(out, S2C_LOGIN_PLUGIN_REQUEST_ID);
        LoginWrapperPacket.writeVarInt(out, messageId);
        LoginWrapperPacket.writeVarInt(out, chBytes.length);
        out.writeBytes(chBytes);
        out.writeBytes(payload);
        return out;
    }

    public static ByteBuf encodeResponse(int messageId, boolean successful, byte[] data) {
        byte[] payload = (successful && data != null) ? data : new byte[0];
        ByteBuf out = Unpooled.buffer(payload.length + 12);
        LoginWrapperPacket.writeVarInt(out, C2S_LOGIN_PLUGIN_RESPONSE_ID);
        LoginWrapperPacket.writeVarInt(out, messageId);
        out.writeBoolean(successful);
        if (successful && payload.length > 0) {
            out.writeBytes(payload);
        }
        return out;
    }
}
