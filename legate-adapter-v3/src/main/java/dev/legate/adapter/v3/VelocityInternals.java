package dev.legate.adapter.v3;

import com.velocitypowered.api.proxy.InboundConnection;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import dev.legate.common.spi.PlatformCapabilities;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelPipeline;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Optional;

/**
 * Cached reflective accessor for Velocity 3.3–3.5 internal connection/pipeline structures.
 *
 * <p>All lookups are fault-tolerant so minor internal signature changes across 3.3/3.4/3.5 or
 * forks degrade gracefully and report explicit capability flags rather than crashing the proxy.
 */
public final class VelocityInternals {
    private static final String MINECRAFT_HANDLER = "handler";

    private volatile Method playerGetConnection;
    private volatile Method serverConnGetConnection;
    private volatile Method mcConnGetChannel;
    private volatile Method inboundGetHandshake;
    private volatile Method handshakeGetServerAddress;
    private volatile Method handshakeSetServerAddress;
    private volatile Field handshakeServerAddressField;
    private volatile boolean initialized;
    private volatile boolean canRewriteHandshake;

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
                canRewriteHandshake,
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
            // Fallback for older Velocity naming
            handshakePacketClass = loadClass("com.velocitypowered.proxy.protocol.packet.Handshake");
        }

        if (connectedPlayerClass != null) {
            playerGetConnection = findNoArgMethod(connectedPlayerClass, "getConnection");
        }
        if (velocityServerConnClass != null) {
            serverConnGetConnection = findNoArgMethod(velocityServerConnClass, "getConnection");
        }
        if (mcConnClass != null) {
            mcConnGetChannel = findNoArgMethod(mcConnClass, "getChannel");
        }
        if (initialInboundClass != null) {
            inboundGetHandshake = findNoArgMethod(initialInboundClass, "getHandshake");
        }
        if (handshakePacketClass != null) {
            handshakeGetServerAddress = findNoArgMethod(handshakePacketClass, "getServerAddress");
            handshakeSetServerAddress = findOneArgMethod(handshakePacketClass, "setServerAddress", String.class);
            handshakeServerAddressField = findField(handshakePacketClass, "serverAddress");
            canRewriteHandshake = handshakeSetServerAddress != null || handshakeServerAddressField != null;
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
            // Fallback for Velocity forks wrapping InitialInboundConnection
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
