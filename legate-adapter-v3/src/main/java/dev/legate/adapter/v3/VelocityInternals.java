package dev.legate.adapter.v3;

import com.velocitypowered.api.proxy.InboundConnection;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import dev.legate.common.protocol.FmlMarkerCodec;
import dev.legate.common.protocol.FmlVersion;
import dev.legate.common.protocol.HandshakePacketCodec;
import dev.legate.common.protocol.LoginPluginCodec;
import dev.legate.common.protocol.LoginWrapperPacket;
import dev.legate.common.protocol.TransactionIdAllocator;
import dev.legate.common.spi.PlatformCapabilities;
import dev.legate.common.spi.SessionBridge;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import io.netty.util.AttributeKey;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Cached reflective accessor for Velocity 3.3–3.5 internal connection/pipeline structures.
 *
 * <p>Wraps Velocity's {@code ConnectionManager} server and backend channel initializers to:
 * <ol>
 *   <li>Capture inbound client {@code \0FML2\0} / {@code \0FML3\0} handshake markers.</li>
 *   <li>Hold Velocity's outbound client {@code LoginSuccess} (0x02) during initial Forge login
 *       so the client remains in {@code LOGIN} wire state while negotiating {@code fml:loginwrapper}
 *       with the Forge backend (preventing PLAY-state packet ID collisions).</li>
 *   <li>Preserve FML markers on outbound backend Handshake packets.</li>
 *   <li>Bridge LOGIN-state {@code fml:loginwrapper} {@code LoginPluginRequest} /
 *       {@code LoginPluginResponse} packets directly between backend and client with isolated
 *       transaction IDs (compression-aware).</li>
 * </ol>
 */
public final class VelocityInternals {
    private static final String MINECRAFT_HANDLER = "handler";
    private static final String MINECRAFT_DECODER = "minecraft-decoder";
    private static final String MINECRAFT_ENCODER = "minecraft-encoder";
    private static final String COMPRESSION_DECODER = "compression-decoder";
    private static final String COMPRESSION_ENCODER = "compression-encoder";
    private static final String CLIENT_BRIDGE_NAME = "legate-client-login-bridge";
    private static final String CLIENT_HOLD_NAME = "legate-client-login-hold";
    private static final String BACKEND_REWRITE_NAME = "legate-backend-handshake-rewrite";
    private static final String BACKEND_BRIDGE_NAME = "legate-backend-login-bridge";

    public static final AttributeKey<FmlVersion> FML_VERSION_KEY =
            AttributeKey.valueOf("legate:fml_version");
    public static final AttributeKey<String> RAW_HANDSHAKE_KEY =
            AttributeKey.valueOf("legate:raw_handshake");
    private static final AttributeKey<BackendLoginBridgeHandler> ACTIVE_BACKEND_BRIDGE_KEY =
            AttributeKey.valueOf("legate:active_backend_bridge");
    private static final AttributeKey<ClientLoginSuccessHoldHandler> CLIENT_HOLD_KEY =
            AttributeKey.valueOf("legate:client_login_hold");

    private volatile Method playerGetConnection;
    private volatile Method serverConnGetConnection;
    private volatile Method mcConnGetChannel;
    private volatile Method mcConnGetAssociation;
    private volatile Method serverConnGetPlayer;
    private volatile Method inboundGetHandshake;
    private volatile Method handshakeGetServerAddress;
    private volatile Method handshakeSetServerAddress;
    private volatile Field handshakeServerAddressField;
    private volatile boolean initialized;
    private volatile boolean canRewriteHandshake;
    private volatile boolean channelHooksInstalled;

    public PlatformCapabilities probe(Player samplePlayer) {
        if (!initialized) {
            initializeStaticProbes();
        }
        boolean hasChannelAccess = playerGetConnection != null && mcConnGetChannel != null;
        boolean hasBackendAccess = serverConnGetConnection != null && mcConnGetChannel != null;
        boolean hasHandshakeRead = inboundGetHandshake != null && handshakeGetServerAddress != null;
        return new PlatformCapabilities(
                hasChannelAccess,
                hasBackendAccess,
                hasHandshakeRead,
                canRewriteHandshake || channelHooksInstalled,
                hasChannelAccess
        );
    }

    public synchronized void initializeStaticProbes() {
        if (initialized) {
            return;
        }
        initialized = true;

        Class<?> connectedPlayerClass = loadClass("com.velocitypowered.proxy.connection.client.ConnectedPlayer");
        Class<?> velocityServerConnClass = loadClass("com.velocitypowered.proxy.connection.backend.VelocityServerConnection");
        Class<?> mcConnClass = loadClass("com.velocitypowered.proxy.connection.MinecraftConnection");
        Class<?> initialInboundClass = loadClass("com.velocitypowered.proxy.connection.client.InitialInboundConnection");
        Class<?> handshakePacketClass = loadClass("com.velocitypowered.proxy.protocol.packet.HandshakePacket");
        if (handshakePacketClass == null) {
            handshakePacketClass = loadClass("com.velocitypowered.proxy.protocol.packet.Handshake");
        }

        if (connectedPlayerClass != null) {
            playerGetConnection = findNoArgMethod(connectedPlayerClass, "getConnection");
        }
        if (velocityServerConnClass != null) {
            serverConnGetConnection = findNoArgMethod(velocityServerConnClass, "getConnection");
            serverConnGetPlayer = findNoArgMethod(velocityServerConnClass, "getPlayer");
        }
        if (mcConnClass != null) {
            mcConnGetChannel = findNoArgMethod(mcConnClass, "getChannel");
            mcConnGetAssociation = findNoArgMethod(mcConnClass, "getAssociation");
        }
        if (initialInboundClass != null) {
            inboundGetHandshake = findNoArgMethod(initialInboundClass, "getHandshake");
        }
        if (handshakePacketClass != null) {
            handshakeGetServerAddress = findNoArgMethod(handshakePacketClass, "getServerAddress");
            if (handshakeGetServerAddress == null) {
                handshakeGetServerAddress = findNoArgMethod(handshakePacketClass, "serverAddress");
            }
            handshakeSetServerAddress = findOneArgMethod(handshakePacketClass, "setServerAddress", String.class);
            handshakeServerAddressField = findField(handshakePacketClass, "serverAddress");
            canRewriteHandshake = handshakeSetServerAddress != null || handshakeServerAddressField != null;
        }
    }

    public String missingProbesSummary() {
        StringBuilder sb = new StringBuilder();
        if (playerGetConnection == null) sb.append("ConnectedPlayer.getConnection, ");
        if (serverConnGetConnection == null) sb.append("VelocityServerConnection.getConnection, ");
        if (mcConnGetChannel == null) sb.append("MinecraftConnection.getChannel, ");
        if (mcConnGetAssociation == null) sb.append("MinecraftConnection.getAssociation, ");
        if (inboundGetHandshake == null) sb.append("InitialInboundConnection.getHandshake, ");
        if (handshakeGetServerAddress == null) sb.append("HandshakePacket.getServerAddress, ");
        if (sb.length() == 0) return "none";
        return sb.substring(0, sb.length() - 2);
    }

    public synchronized boolean installChannelHooks(ProxyServer server, SessionBridge bridge) {
        if (channelHooksInstalled) {
            return true;
        }
        if (server == null) {
            return false;
        }
        try {
            Object cm = getConnectionManager(server);
            if (cm == null) {
                bridge.debug("Channel hook install failed: ConnectionManager not found on {}", server.getClass().getName());
                return false;
            }

            boolean clientOk = wrapInitializerHolder(cm, "getServerChannelInitializer", "serverChannelInitializer",
                    bridge, delegate -> new ChannelInitializer<>() {
                        @Override
                        protected void initChannel(Channel ch) throws Exception {
                            invokeInitChannel(delegate, ch);
                            ChannelPipeline pipeline = ch.pipeline();
                            if (pipeline.get(CLIENT_BRIDGE_NAME) == null) {
                                addBeforeDecoder(pipeline, CLIENT_BRIDGE_NAME, new ClientLoginBridgeHandler(bridge));
                            }
                            if (pipeline.get(CLIENT_HOLD_NAME) == null) {
                                ClientLoginSuccessHoldHandler holdHandler = new ClientLoginSuccessHoldHandler(bridge);
                                ch.attr(CLIENT_HOLD_KEY).set(holdHandler);
                                addAfterEncoder(pipeline, CLIENT_HOLD_NAME, holdHandler);
                            }
                        }
                    });

            boolean backendOk = wrapInitializerHolder(cm, "getBackendChannelInitializer", "backendChannelInitializer",
                    bridge, delegate -> new ChannelInitializer<>() {
                        @Override
                        protected void initChannel(Channel ch) throws Exception {
                            invokeInitChannel(delegate, ch);
                            ChannelPipeline pipeline = ch.pipeline();
                            if (pipeline.get(BACKEND_REWRITE_NAME) == null) {
                                addBeforeEncoder(pipeline, BACKEND_REWRITE_NAME,
                                        new BackendHandshakeRewriteHandler(VelocityInternals.this, bridge));
                            }
                            if (pipeline.get(BACKEND_BRIDGE_NAME) == null) {
                                addBeforeDecoder(pipeline, BACKEND_BRIDGE_NAME,
                                        new BackendLoginBridgeHandler(VelocityInternals.this, bridge));
                            }
                        }
                    });

            channelHooksInstalled = clientOk && backendOk;
            return channelHooksInstalled;
        } catch (ReflectiveOperationException e) {
            bridge.debug("Failed to install Velocity channel initializer hooks: {}", e.getMessage());
            return false;
        }
    }

    private static Object getConnectionManager(ProxyServer server) throws ReflectiveOperationException {
        Method getCm = findNoArgMethod(server.getClass(), "getConnectionManager");
        if (getCm != null) {
            Object cm = getCm.invoke(server);
            if (cm != null) {
                return cm;
            }
        }
        Field cmField = findField(server.getClass(), "cm");
        if (cmField != null) {
            return cmField.get(server);
        }
        return null;
    }

    private static void addBeforeDecoder(ChannelPipeline pipeline, String name, ChannelHandler handler) {
        if (pipeline.get(MINECRAFT_DECODER) != null) {
            pipeline.addBefore(MINECRAFT_DECODER, name, handler);
        } else {
            pipeline.addFirst(name, handler);
        }
    }

    private static void addBeforeEncoder(ChannelPipeline pipeline, String name, ChannelHandler handler) {
        if (pipeline.get(MINECRAFT_ENCODER) != null) {
            pipeline.addBefore(MINECRAFT_ENCODER, name, handler);
        } else {
            pipeline.addFirst(name, handler);
        }
    }

    private static void addAfterEncoder(ChannelPipeline pipeline, String name, ChannelHandler handler) {
        if (pipeline.get(MINECRAFT_ENCODER) != null) {
            pipeline.addAfter(MINECRAFT_ENCODER, name, handler);
        } else {
            pipeline.addLast(name, handler);
        }
    }

    private static boolean ensureAfterCompressionDecoder(
            ChannelHandlerContext ctx,
            String selfName,
            ChannelHandler self,
            Object msg
    ) {
        ChannelPipeline pipeline = ctx.pipeline();
        if (pipeline.get(COMPRESSION_DECODER) == null) {
            return false;
        }
        List<String> names = pipeline.names();
        int selfIdx = names.indexOf(selfName);
        int compIdx = names.indexOf(COMPRESSION_DECODER);
        if (selfIdx >= 0 && compIdx > selfIdx) {
            pipeline.remove(self);
            pipeline.addAfter(COMPRESSION_DECODER, selfName, self);
            ChannelHandlerContext compCtx = pipeline.context(COMPRESSION_DECODER);
            if (compCtx != null && compCtx.handler() instanceof io.netty.channel.ChannelInboundHandler inbound) {
                try {
                    inbound.channelRead(compCtx, msg);
                } catch (Exception e) {
                    compCtx.fireExceptionCaught(e);
                }
            } else {
                ctx.fireChannelRead(msg);
            }
            return true;
        }
        return false;
    }

    private static boolean ensureAfterCompressionEncoder(
            ChannelHandlerContext ctx,
            String selfName,
            ChannelHandler self,
            Object msg,
            ChannelPromise promise
    ) {
        ChannelPipeline pipeline = ctx.pipeline();
        if (pipeline.get(COMPRESSION_ENCODER) == null) {
            return false;
        }
        List<String> names = pipeline.names();
        int selfIdx = names.indexOf(selfName);
        int compIdx = names.indexOf(COMPRESSION_ENCODER);
        if (selfIdx >= 0 && compIdx > selfIdx) {
            // Outbound flows tail -> head: handler -> minecraft-encoder -> compression-encoder -> frame-encoder
            // We want to sit AFTER compression-encoder in pipeline order (i.e., closer to minecraft-encoder)
            // so we always inspect uncompressed frames!
            pipeline.remove(self);
            pipeline.addAfter(COMPRESSION_ENCODER, selfName, self);
            ChannelHandlerContext newCtx = pipeline.context(self);
            if (newCtx != null) {
                newCtx.write(msg, promise);
            } else {
                ctx.write(msg, promise);
            }
            return true;
        }
        return false;
    }

    private static void writeRawFrameToPeer(Channel peerChannel, ByteBuf rawFrame) {
        ChannelHandlerContext encCtx = peerChannel.pipeline().context(MINECRAFT_ENCODER);
        if (encCtx != null) {
            encCtx.writeAndFlush(rawFrame);
        } else {
            peerChannel.writeAndFlush(rawFrame);
        }
    }

    @FunctionalInterface
    private interface InitializerWrapper {
        ChannelInitializer<Channel> wrap(ChannelInitializer<Channel> original);
    }

    @SuppressWarnings("unchecked")
    private boolean wrapInitializerHolder(
            Object cm,
            String holderGetterName,
            String holderFieldName,
            SessionBridge bridge,
            InitializerWrapper wrapper
    ) throws ReflectiveOperationException {
        Object holder = null;
        Method getHolder = findNoArgMethod(cm.getClass(), holderGetterName);
        if (getHolder != null) {
            holder = getHolder.invoke(cm);
        }
        if (holder == null) {
            Field field = findField(cm.getClass(), holderFieldName);
            if (field != null) {
                holder = field.get(cm);
            }
        }
        if (holder == null) {
            bridge.debug("Channel hook install failed: {} / {} not found on {}",
                    holderGetterName, holderFieldName, cm.getClass().getName());
            return false;
        }
        Method getMethod = findNoArgMethod(holder.getClass(), "get");
        ChannelInitializer<Channel> original = null;
        if (getMethod != null) {
            Object val = getMethod.invoke(holder);
            if (val instanceof ChannelInitializer<?>) {
                original = (ChannelInitializer<Channel>) val;
            }
        }
        Field initField = findField(holder.getClass(), "initializer");
        if (original == null && initField != null) {
            Object val = initField.get(holder);
            if (val instanceof ChannelInitializer<?>) {
                original = (ChannelInitializer<Channel>) val;
            }
        }
        if (original == null) {
            bridge.debug("Channel hook install failed: could not read ChannelInitializer from {}",
                    holder.getClass().getName());
            return false;
        }
        ChannelInitializer<Channel> wrapped = wrapper.wrap(original);
        Method setMethod = findOneArgMethod(holder.getClass(), "set", ChannelInitializer.class);
        if (setMethod != null) {
            setMethod.invoke(holder, wrapped);
            return true;
        }
        if (initField != null) {
            initField.set(holder, wrapped);
            return true;
        }
        bridge.debug("Channel hook install failed: could not replace ChannelInitializer on {}",
                holder.getClass().getName());
        return false;
    }

    private static void invokeInitChannel(ChannelInitializer<Channel> delegate, Channel ch) throws Exception {
        Method initChannel = ChannelInitializer.class.getDeclaredMethod("initChannel", Channel.class);
        initChannel.trySetAccessible();
        initChannel.invoke(delegate, ch);
    }

    Optional<Channel> resolveClientChannelForBackend(Channel backendChannel) {
        if (backendChannel == null) {
            return Optional.empty();
        }
        ChannelHandler handler = backendChannel.pipeline().get(MINECRAFT_HANDLER);
        if (handler == null || mcConnGetAssociation == null) {
            return Optional.empty();
        }
        try {
            Object association = mcConnGetAssociation.invoke(handler);
            if (association == null) {
                return Optional.empty();
            }
            Method getPlayer = serverConnGetPlayer;
            if (getPlayer == null || !getPlayer.getDeclaringClass().isInstance(association)) {
                getPlayer = findNoArgMethod(association.getClass(), "getPlayer");
            }
            if (getPlayer == null) {
                return Optional.empty();
            }
            Object playerObj = getPlayer.invoke(association);
            if (!(playerObj instanceof Player player)) {
                return Optional.empty();
            }
            return getClientChannel(player);
        } catch (ReflectiveOperationException ignored) {
            return Optional.empty();
        }
    }

    FmlVersion resolveClientFmlVersion(Channel backendChannel) {
        return resolveClientChannelForBackend(backendChannel)
                .map(ch -> ch.attr(FML_VERSION_KEY).get())
                .orElse(FmlVersion.NONE);
    }

    /**
     * Holds Velocity's initial outbound {@code ServerLoginSuccessPacket} object (sits between
     * {@code handler} and {@code minecraft-encoder}, completely immune to compression ordering)
     * so the Forge 1.13–1.20.1 client remains in {@code LOGIN} wire state while negotiating
     * {@code fml:loginwrapper} with the initial Forge backend.
     */
    @ChannelHandler.Sharable
    private static final class ClientLoginSuccessHoldHandler extends ChannelOutboundHandlerAdapter {
        private static final int MAX_HELD_PLAY_PACKETS = 64;

        private final SessionBridge bridge;
        private volatile boolean holding;
        private volatile boolean released;
        private ByteBuf heldLoginSuccessFrame;
        private final java.util.List<Object> heldPlayPackets = new java.util.ArrayList<>();
        private ChannelHandlerContext savedCtx;

        ClientLoginSuccessHoldHandler(SessionBridge bridge) {
            this.bridge = bridge;
        }

        @Override
        public void handlerAdded(ChannelHandlerContext ctx) {
            this.savedCtx = ctx;
        }

        @Override
        public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
            if (released) {
                super.write(ctx, msg, promise);
                return;
            }
            if (holding) {
                String simpleName = msg == null ? "" : msg.getClass().getSimpleName();
                if (simpleName.contains("JoinGame") || heldPlayPackets.size() >= MAX_HELD_PLAY_PACKETS) {
                    flushAllHeld(ctx, "before " + simpleName);
                    super.write(ctx, msg, promise);
                    return;
                }
                heldPlayPackets.add(msg);
                promise.setSuccess();
                bridge.debug("Queued outbound {} while {} client finishes FML login",
                        simpleName, ctx.channel().attr(FML_VERSION_KEY).get());
                return;
            }
            if (msg != null) {
                FmlVersion fml = ctx.channel().attr(FML_VERSION_KEY).get();
                if (fml != null && fml.isForge()) {
                    String simpleName = msg.getClass().getSimpleName();
                    if (simpleName.contains("LoginSuccess")) {
                        ByteBuf encoded = encodeWhileInLoginState(ctx, msg);
                        if (encoded != null) {
                            holding = true;
                            heldLoginSuccessFrame = encoded;
                            savedCtx = ctx;
                            promise.setSuccess();
                            bridge.debug("Held outbound client {} ({} bytes encoded in LOGIN state) for {}",
                                    simpleName, encoded.readableBytes(), fml);
                            return;
                        }
                        bridge.debug("Could not pre-encode {}; passing through without hold", simpleName);
                    }
                } else if (fml == FmlVersion.NONE) {
                    released = true;
                    ctx.pipeline().remove(this);
                }
            }
            super.write(ctx, msg, promise);
        }

        private static ByteBuf encodeWhileInLoginState(ChannelHandlerContext ctx, Object loginSuccessPacket) {
            ChannelHandlerContext encCtx = ctx.pipeline().context(MINECRAFT_ENCODER);
            if (encCtx == null) {
                return null;
            }
            Object encoder = encCtx.handler();
            ByteBuf out = ctx.alloc().buffer();
            try {
                Method encodeMethod = null;
                Class<?> current = encoder.getClass();
                while (current != null && current != Object.class && encodeMethod == null) {
                    for (Method m : current.getDeclaredMethods()) {
                        if ("encode".equals(m.getName()) && m.getParameterCount() == 3
                                && m.getParameterTypes()[0].isAssignableFrom(ChannelHandlerContext.class)
                                && m.getParameterTypes()[2].isAssignableFrom(ByteBuf.class)) {
                            m.trySetAccessible();
                            encodeMethod = m;
                            break;
                        }
                    }
                    current = current.getSuperclass();
                }
                if (encodeMethod == null) {
                    out.release();
                    return null;
                }
                encodeMethod.invoke(encoder, encCtx, loginSuccessPacket, out);
                if (!out.isReadable()) {
                    out.release();
                    return null;
                }
                return out;
            } catch (ReflectiveOperationException e) {
                out.release();
                return null;
            }
        }

        private void flushAllHeld(ChannelHandlerContext ctx, String reason) {
            if (released) {
                return;
            }
            released = true;
            holding = false;
            ByteBuf heldFrame = heldLoginSuccessFrame;
            heldLoginSuccessFrame = null;
            if (heldFrame != null && ctx != null && !ctx.isRemoved()) {
                bridge.debug("Releasing held client LoginSuccess frame ({} bytes, {}, queuedPlay={})",
                        heldFrame.readableBytes(), reason, heldPlayPackets.size());
                // Write raw LOGIN-encoded ByteBuf straight into pe-encoder-packetevents -> compression -> cipher
                writeRawFrameToPeer(ctx.channel(), heldFrame);
                for (Object pkt : heldPlayPackets) {
                    ctx.write(pkt);
                }
                ctx.flush();
            } else if (heldFrame != null) {
                heldFrame.release();
            }
            heldPlayPackets.clear();
            if (ctx != null && ctx.pipeline().context(this) != null) {
                ctx.pipeline().remove(this);
            }
        }

        void releaseHeld(Channel clientChannel, String reason) {
            if (clientChannel == null) {
                return;
            }
            Runnable task = () -> flushAllHeld(savedCtx, reason);
            if (clientChannel.eventLoop().inEventLoop()) {
                task.run();
            } else {
                clientChannel.eventLoop().execute(task);
            }
        }

        @Override
        public void close(ChannelHandlerContext ctx, ChannelPromise promise) throws Exception {
            ByteBuf heldFrame = heldLoginSuccessFrame;
            heldLoginSuccessFrame = null;
            if (heldFrame != null) {
                heldFrame.release();
            }
            heldPlayPackets.clear();
            released = true;
            super.close(ctx, promise);
        }
    }

    @ChannelHandler.Sharable
    private static final class ClientLoginBridgeHandler extends ChannelInboundHandlerAdapter {
        private final SessionBridge bridge;
        private boolean handshakeCaptured;

        ClientLoginBridgeHandler(SessionBridge bridge) {
            this.bridge = bridge;
        }

        @Override
        public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
            if (ensureAfterCompressionDecoder(ctx, CLIENT_BRIDGE_NAME, this, msg)) {
                return;
            }
            if (msg instanceof ByteBuf buf) {
                if (!handshakeCaptured) {
                    HandshakePacketCodec.HandshakeData data = HandshakePacketCodec.peek(buf);
                    if (data != null) {
                        handshakeCaptured = true;
                        if (!data.isLogin()) {
                            ctx.pipeline().remove(this);
                            super.channelRead(ctx, msg);
                            return;
                        }
                        FmlMarkerCodec.ParsedAddress parsed = FmlMarkerCodec.parse(data.serverAddress());
                        if (parsed.isForge()) {
                            ctx.channel().attr(FML_VERSION_KEY).set(parsed.fmlVersion());
                            ctx.channel().attr(RAW_HANDSHAKE_KEY).set(data.serverAddress());
                            bridge.debug("Captured inbound {} handshake (protocol={}, host={})",
                                    parsed.fmlVersion(), data.protocolVersion(), parsed.cleanHost());
                        } else {
                            ctx.channel().attr(FML_VERSION_KEY).set(FmlVersion.NONE);
                            bridge.debug("Inbound non-Forge handshake (protocol={}, host={})",
                                    data.protocolVersion(), parsed.cleanHost());
                            ctx.pipeline().remove(this);
                        }
                    }
                    super.channelRead(ctx, msg);
                    return;
                }

                BackendLoginBridgeHandler activeBridge = ctx.channel().attr(ACTIVE_BACKEND_BRIDGE_KEY).get();
                if (activeBridge != null) {
                    LoginPluginCodec.ResponseData resp = LoginPluginCodec.peekResponse(buf, LoginWrapperPacket.DEFAULT_MAX_BYTES);
                    if (resp != null && activeBridge.txAllocator.isForgeTransactionId(resp.messageId())) {
                        OptionalInt backendIdOpt = activeBridge.txAllocator.consumeBackendId(resp.messageId());
                        if (backendIdOpt.isPresent()) {
                            int backendId = backendIdOpt.getAsInt();
                            bridge.debug("Bridged C->S fml:loginwrapper response (proxyId={} -> backendId={}, ok={}, bytes={})",
                                    resp.messageId(), backendId, resp.successful(), resp.data().length);
                            ByteBuf rewritten = LoginPluginCodec.encodeResponse(backendId, resp.successful(), resp.data());
                            buf.release();
                            writeRawFrameToPeer(activeBridge.backendChannel, rewritten);
                            return;
                        }
                    }
                }
            }
            super.channelRead(ctx, msg);
        }

        @Override
        public void channelInactive(ChannelHandlerContext ctx) throws Exception {
            BackendLoginBridgeHandler activeBridge = ctx.channel().attr(ACTIVE_BACKEND_BRIDGE_KEY).getAndSet(null);
            if (activeBridge != null) {
                activeBridge.txAllocator.clear();
            }
            super.channelInactive(ctx);
        }
    }

    private static final class BackendHandshakeRewriteHandler extends ChannelDuplexHandler {
        private final VelocityInternals internals;
        private final SessionBridge bridge;
        private boolean handled;

        BackendHandshakeRewriteHandler(VelocityInternals internals, SessionBridge bridge) {
            this.internals = internals;
            this.bridge = bridge;
        }

        @Override
        public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
            if (!handled && msg instanceof ByteBuf buf) {
                HandshakePacketCodec.HandshakeData data = HandshakePacketCodec.peek(buf);
                if (data != null && data.isLogin()) {
                    handled = true;
                    FmlVersion clientFml = internals.resolveClientFmlVersion(ctx.channel());
                    if (clientFml.isForge()) {
                        ByteBuf rewritten = HandshakePacketCodec.rewriteAddressIfNeeded(buf, clientFml);
                        if (rewritten != null) {
                            bridge.debug("Rewrote outbound backend handshake to include {} (host={})",
                                    clientFml, FmlMarkerCodec.parse(data.serverAddress()).cleanHost());
                            buf.release();
                            ctx.write(rewritten, promise);
                            ctx.pipeline().remove(this);
                            return;
                        }
                        bridge.debug("Backend handshake already carries {} (host={})",
                                clientFml, FmlMarkerCodec.parse(data.serverAddress()).cleanHost());
                    } else {
                        bridge.debug("Skipped backend handshake rewrite: clientFml=NONE (host={})",
                                FmlMarkerCodec.parse(data.serverAddress()).cleanHost());
                    }
                    ctx.pipeline().remove(this);
                }
            }
            super.write(ctx, msg, promise);
        }
    }

    @ChannelHandler.Sharable
    private static final class BackendLoginBridgeHandler extends ChannelInboundHandlerAdapter {
        private final VelocityInternals internals;
        private final SessionBridge bridge;
        final TransactionIdAllocator txAllocator = new TransactionIdAllocator();
        volatile Channel backendChannel;
        private volatile Channel clientChannel;

        BackendLoginBridgeHandler(VelocityInternals internals, SessionBridge bridge) {
            this.internals = internals;
            this.bridge = bridge;
        }

        @Override
        public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
            if (ensureAfterCompressionDecoder(ctx, BACKEND_BRIDGE_NAME, this, msg)) {
                return;
            }
            if (msg instanceof ByteBuf buf) {
                int packetId = LoginPluginCodec.peekPacketId(buf);
                if (packetId == LoginPluginCodec.S2C_LOGIN_PLUGIN_REQUEST_ID) {
                    LoginPluginCodec.RequestData req = LoginPluginCodec.peekRequest(buf, LoginWrapperPacket.DEFAULT_MAX_BYTES);
                    if (req != null && req.isFmlLoginWrapper()) {
                        Optional<Channel> clientOpt = resolveOrCacheClient(ctx.channel());
                        if (clientOpt.isPresent()) {
                            Channel peer = clientOpt.get();
                            FmlVersion fml = peer.attr(FML_VERSION_KEY).get();
                            if (fml != null && fml.isForge() && peer.isActive()) {
                                this.backendChannel = ctx.channel();
                                peer.attr(ACTIVE_BACKEND_BRIDGE_KEY).set(this);
                                int proxyId = txAllocator.allocateForBackendId(req.messageId());
                                bridge.debug("Bridged S->C fml:loginwrapper request (backendId={} -> proxyId={}, bytes={})",
                                        req.messageId(), proxyId, req.data().length);
                                ByteBuf rewritten = LoginPluginCodec.encodeRequest(proxyId, req.channel(), req.data());
                                buf.release();
                                writeRawFrameToPeer(peer, rewritten);
                                return;
                            }
                        }
                    }
                } else if (packetId == LoginPluginCodec.S2C_LOGIN_SUCCESS_ID) {
                    releaseClientHold("backend LoginSuccess");
                    cleanup();
                    ctx.pipeline().remove(this);
                } else if (packetId == LoginPluginCodec.S2C_DISCONNECT_ID) {
                    releaseClientHold("backend Disconnect");
                    cleanup();
                    ctx.pipeline().remove(this);
                }
            }
            super.channelRead(ctx, msg);
        }

        @Override
        public void channelInactive(ChannelHandlerContext ctx) throws Exception {
            releaseClientHold("backend channelInactive");
            cleanup();
            super.channelInactive(ctx);
        }

        private Optional<Channel> resolveOrCacheClient(Channel backend) {
            if (clientChannel != null) {
                return Optional.of(clientChannel);
            }
            Optional<Channel> resolved = internals.resolveClientChannelForBackend(backend);
            resolved.ifPresent(ch -> this.clientChannel = ch);
            return resolved;
        }

        private void releaseClientHold(String reason) {
            Channel peer = this.clientChannel;
            if (peer == null) {
                return;
            }
            ClientLoginSuccessHoldHandler hold = peer.attr(CLIENT_HOLD_KEY).getAndSet(null);
            if (hold != null) {
                hold.releaseHeld(peer, reason);
            }
        }

        private void cleanup() {
            Channel peer = this.clientChannel;
            if (peer != null) {
                peer.attr(ACTIVE_BACKEND_BRIDGE_KEY).compareAndSet(this, null);
            }
            txAllocator.clear();
        }
    }

    public Optional<Channel> getClientChannel(Player player) {
        return invokeForChannel(player, playerGetConnection);
    }

    public Optional<Channel> getBackendChannel(ServerConnection serverConnection) {
        return invokeForChannel(serverConnection, serverConnGetConnection);
    }

    public Optional<String> readHandshakeAddress(InboundConnection connection) {
        if (connection == null) {
            return Optional.empty();
        }
        Object handshake = getHandshakeObject(connection);
        if (handshake == null) {
            return Optional.empty();
        }
        try {
            if (handshakeGetServerAddress != null) {
                Object value = handshakeGetServerAddress.invoke(handshake);
                if (value instanceof String s) {
                    return Optional.of(s);
                }
            }
            if (handshakeServerAddressField != null) {
                Object value = handshakeServerAddressField.get(handshake);
                if (value instanceof String s) {
                    return Optional.of(s);
                }
            }
        } catch (ReflectiveOperationException ignored) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    public boolean rewriteHandshakeAddress(InboundConnection connection, String newAddress) {
        if (connection == null || newAddress == null) {
            return false;
        }
        Object handshake = getHandshakeObject(connection);
        if (handshake == null) {
            return false;
        }
        try {
            if (handshakeSetServerAddress != null) {
                handshakeSetServerAddress.invoke(handshake, newAddress);
                return true;
            }
            if (handshakeServerAddressField != null) {
                handshakeServerAddressField.set(handshake, newAddress);
                return true;
            }
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
        return false;
    }

    public boolean injectBeforeHandler(Channel channel, String handlerName, Object handlerObj) {
        if (channel == null || !(handlerObj instanceof ChannelHandler handler)) {
            return false;
        }
        ChannelPipeline pipeline = channel.pipeline();
        if (pipeline.get(handlerName) != null) {
            return true;
        }
        if (pipeline.get(MINECRAFT_HANDLER) != null) {
            pipeline.addBefore(MINECRAFT_HANDLER, handlerName, handler);
        } else {
            pipeline.addLast(handlerName, handler);
        }
        return true;
    }

    public boolean removeHandler(Channel channel, String handlerName) {
        if (channel == null) {
            return false;
        }
        ChannelPipeline pipeline = channel.pipeline();
        if (pipeline.get(handlerName) != null) {
            pipeline.remove(handlerName);
            return true;
        }
        return false;
    }

    protected Object getHandshakeObject(InboundConnection connection) {
        try {
            Method method = inboundGetHandshake;
            if (method != null && method.getDeclaringClass().isInstance(connection)) {
                return method.invoke(connection);
            }
            Method fallback = findNoArgMethod(connection.getClass(), "getHandshake");
            if (fallback != null) {
                return fallback.invoke(connection);
            }
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
        return null;
    }

    protected Optional<Channel> invokeForChannel(Object owner, Method getConnMethod) {
        if (owner == null || mcConnGetChannel == null) {
            return Optional.empty();
        }
        try {
            Method connMethod = getConnMethod;
            if (connMethod == null || !connMethod.getDeclaringClass().isInstance(owner)) {
                connMethod = findNoArgMethod(owner.getClass(), "getConnection");
            }
            if (connMethod == null) {
                return Optional.empty();
            }
            Object mcConn = connMethod.invoke(owner);
            if (mcConn == null) {
                return Optional.empty();
            }
            Object ch = mcConnGetChannel.invoke(mcConn);
            return ch instanceof Channel channel ? Optional.of(channel) : Optional.empty();
        } catch (ReflectiveOperationException ignored) {
            return Optional.empty();
        }
    }

    protected static Class<?> loadClass(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException ignored) {
            return null;
        }
    }

    protected static Method findNoArgMethod(Class<?> type, String name) {
        Class<?> current = type;
        while (current != null && current != Object.class) {
            try {
                Method method = current.getDeclaredMethod(name);
                method.trySetAccessible();
                return method;
            } catch (NoSuchMethodException ignored) {
                current = current.getSuperclass();
            }
        }
        return null;
    }

    protected static Method findOneArgMethod(Class<?> type, String name, Class<?> paramType) {
        Class<?> current = type;
        while (current != null && current != Object.class) {
            try {
                Method method = current.getDeclaredMethod(name, paramType);
                method.trySetAccessible();
                return method;
            } catch (NoSuchMethodException ignored) {
                current = current.getSuperclass();
            }
        }
        return null;
    }

    protected static Field findField(Class<?> type, String name) {
        Class<?> current = type;
        while (current != null && current != Object.class) {
            try {
                Field field = current.getDeclaredField(name);
                field.trySetAccessible();
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        return null;
    }
}
