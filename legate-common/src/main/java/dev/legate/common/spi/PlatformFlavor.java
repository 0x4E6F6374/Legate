package dev.legate.common.spi;

/**
 * Identified Velocity runtime flavor selected by runtime detection.
 */
public enum PlatformFlavor {
    VELOCITY_3_3("Velocity 3.3.x"),
    VELOCITY_3_4("Velocity 3.4.x"),
    VELOCITY_3_5("Velocity 3.5.x"),
    VELOCITY_CTD("Velocity-CTD"),
    VELOCITY_4("Velocity 4.x"),
    UNKNOWN_FALLBACK("Unknown Velocity (Fallback)");

    private final String displayName;

    PlatformFlavor(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
