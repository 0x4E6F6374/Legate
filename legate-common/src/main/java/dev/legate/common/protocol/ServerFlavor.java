package dev.legate.common.protocol;

/**
 * Classifies a backend server's mod loader / forwarding flavor.
 */
public enum ServerFlavor {
    UNKNOWN,
    VANILLA,
    FML2,
    FML3;

    public boolean isForge() {
        return this == FML2 || this == FML3;
    }

    public FmlVersion toFmlVersion() {
        return switch (this) {
            case FML2 -> FmlVersion.FML2;
            case FML3 -> FmlVersion.FML3;
            default -> FmlVersion.NONE;
        };
    }

    public static ServerFlavor fromFmlVersion(FmlVersion version) {
        return switch (version) {
            case FML2 -> FML2;
            case FML3 -> FML3;
            case NONE -> VANILLA;
        };
    }
}
