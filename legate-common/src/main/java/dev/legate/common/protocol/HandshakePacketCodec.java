package dev.legate.common.protocol;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * Raw {@code ByteBuf} codec for the Minecraft Handshake packet (C-&gt;S, state HANDSHAKING, ID 0x00).
 *
 * <p>Operating directly on the decoded frame {@link ByteBuf} keeps handshake marker detection and
 * rewriting resilient across Velocity 3.3–3.5 and fork internal class refactors.
 */
public final class HandshakePacketCodec {
    public static final int HANDSHAKE_PACKET_ID = 0x00;
    public static final int NEXT_STATE_LOGIN = 2;

    private HandshakePacketCodec() {
    }

    public record HandshakeData(int protocolVersion, String serverAddress, int serverPort, int nextState) {
        public boolean isLogin() {
            return nextState == NEXT_STATE_LOGIN;
        }
    }

    /**
     * Attempts to peek a {@link HandshakeData} from a frame {@link ByteBuf} (packetId + body).
     * Leaves the buffer's {@code readerIndex} unchanged.
     *
     * @return parsed handshake or {@code null} if the buffer is not a valid handshake packet
     */
    public static HandshakeData peek(ByteBuf buf) {
        if (buf == null || !buf.isReadable()) {
            return null;
        }
        int savedIndex = buf.readerIndex();
        try {
            int packetId = LoginWrapperPacket.readVarInt(buf);
            if (packetId != HANDSHAKE_PACKET_ID) {
                return null;
            }
            int protocolVersion = LoginWrapperPacket.readVarInt(buf);
            int addrLen = LoginWrapperPacket.readVarInt(buf);
            if (addrLen < 0 || addrLen > 32767 || buf.readableBytes() < addrLen + 2) {
                return null;
            }
            byte[] addrBytes = new byte[addrLen];
            buf.readBytes(addrBytes);
            String serverAddress = new String(addrBytes, StandardCharsets.UTF_8);
            int serverPort = buf.readUnsignedShort();
            int nextState = LoginWrapperPacket.readVarInt(buf);
            return new HandshakeData(protocolVersion, serverAddress, serverPort, nextState);
        } catch (IllegalArgumentException ignored) {
            return null;
        } finally {
            buf.readerIndex(savedIndex);
        }
    }

    /**
     * Encodes a {@link HandshakeData} into a newly allocated frame {@link ByteBuf}.
     */
    public static ByteBuf encode(HandshakeData data) {
        Objects.requireNonNull(data, "data");
        byte[] addrBytes = data.serverAddress().getBytes(StandardCharsets.UTF_8);
        ByteBuf out = Unpooled.buffer(addrBytes.length + 16);
        LoginWrapperPacket.writeVarInt(out, HANDSHAKE_PACKET_ID);
        LoginWrapperPacket.writeVarInt(out, data.protocolVersion());
        LoginWrapperPacket.writeVarInt(out, addrBytes.length);
        out.writeBytes(addrBytes);
        out.writeShort(data.serverPort());
        LoginWrapperPacket.writeVarInt(out, data.nextState());
        return out;
    }

    /**
     * Rewrites only the {@code serverAddress} of a raw handshake frame if it represents a LOGIN
     * handshake and its address changes.
     *
     * @return a new {@link ByteBuf} with the rewritten packet, or {@code null} if unchanged/not a login handshake
     */
    public static ByteBuf rewriteAddressIfNeeded(ByteBuf buf, FmlVersion targetFmlVersion) {
        HandshakeData data = peek(buf);
        if (data == null || !data.isLogin()) {
            return null;
        }
        String updatedAddress = FmlMarkerCodec.withFmlMarker(data.serverAddress(), targetFmlVersion);
        if (updatedAddress.equals(data.serverAddress())) {
            return null;
        }
        return encode(new HandshakeData(data.protocolVersion(), updatedAddress, data.serverPort(), data.nextState()));
    }
}
