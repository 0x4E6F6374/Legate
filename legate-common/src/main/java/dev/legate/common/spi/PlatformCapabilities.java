package dev.legate.common.spi;

/**
 * Explicit capability flags reported by a {@link PlatformAdapter} at startup so operators
 * can diagnose partial compatibility cleanly instead of encountering silent failures.
 */
public record PlatformCapabilities(
        boolean canInjectClientPipeline,
        boolean canInjectBackendPipeline,
        boolean canReadHandshakeAddress,
        boolean canRewriteHandshakeAddress,
        boolean canTriggerPlayReset
) {
    public static PlatformCapabilities none() {
        return new PlatformCapabilities(false, false, false, false, false);
    }

    public static PlatformCapabilities full() {
        return new PlatformCapabilities(true, true, true, true, true);
    }

    public boolean supportsModernForge() {
        return canInjectClientPipeline && canReadHandshakeAddress;
    }

    public boolean supportsSeamlessSwitch() {
        return canInjectClientPipeline && canInjectBackendPipeline && canTriggerPlayReset;
    }
}
