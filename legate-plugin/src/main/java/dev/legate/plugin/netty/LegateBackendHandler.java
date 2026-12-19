package dev.legate.plugin.netty;

import dev.legate.common.session.ConnectionContext;
import dev.legate.common.spi.SessionBridge;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;

/**
 * Backend-side Netty pipeline handler injected ahead of Velocity's backend session handler to
 * track FML2/FML3 negotiation and coordinate server switch handshakes.
 */
public final class LegateBackendHandler extends ChannelDuplexHandler {
    public static final String HANDLER_NAME = "legate-backend-handler";

    private final ConnectionContext context;
    private final String serverName;
    private final SessionBridge bridge;

    public LegateBackendHandler(ConnectionContext context, String serverName, SessionBridge bridge) {
        this.context = context;
        this.serverName = serverName;
        this.bridge = bridge;
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        super.channelRead(ctx, msg);
    }

    @Override
    public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
        super.write(ctx, msg, promise);
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) throws Exception {
        bridge.debug("Backend pipeline exception for {} on {}: {}",
                context.username(), serverName, cause.getMessage());
        super.exceptionCaught(ctx, cause);
    }
}
