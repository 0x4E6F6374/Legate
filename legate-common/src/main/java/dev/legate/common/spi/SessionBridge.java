package dev.legate.common.spi;

import dev.legate.common.protocol.FmlVersion;
import dev.legate.common.session.ConnectionContext;
import dev.legate.common.session.SwitchPlan;

/**
 * Callback bridge invoked by platform adapter hooks into {@code legate-plugin} logic.
 */
public interface SessionBridge {
    void onClientHandshakeDetected(ConnectionContext context, String rawAddress, FmlVersion fmlVersion);

    void onResetTriggered(ConnectionContext context, String targetServerName, SwitchPlan plan);

    void onResetCompleted(ConnectionContext context, String targetServerName);

    void onResetFailed(ConnectionContext context, String targetServerName, Throwable cause);

    void debug(String message, Object... args);
}
