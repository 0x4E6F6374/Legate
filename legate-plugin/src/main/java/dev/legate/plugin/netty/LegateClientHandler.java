package dev.legate.plugin.netty;

import dev.legate.common.session.ConnectionContext;
import dev.legate.common.spi.SessionBridge;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;

/**
 * Client-side Netty pipeline handler injected ahead of Velocity's session handler to observe
 * Forge channel lifecycles and coordinate switch/reset transitions.
 */
public final class LegateClientHandler extends ChannelDuplexHandler {
    public static final String HANDLER_NAME = "legate-client-handler";

    private final ConnectionContext context;
    private final SessionBridge bridge;

    public LegateClientHandler(ConnectionContext context, SessionBridge bridge) {
        this.context = context;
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
        bridge.debug("Client pipeline exception for {}: {}", context.username(), cause.getMessage());
        super.exceptionCaught(ctx, cause);
    }
}
