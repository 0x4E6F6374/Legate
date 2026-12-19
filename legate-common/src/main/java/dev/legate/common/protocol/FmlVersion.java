package dev.legate.common.protocol;

/**
 * Represents the Forge Mod Loader (FML) handshake version marker carried in the
 * Minecraft Handshake packet's server address field.
 */
public enum FmlVersion {
    NONE("", 0),
    /** Forge 1.13 – 1.17.1 (protocol 393 – 756). */
    FML2("\0FML2\0", 2),
    /** Forge 1.18 – 1.20.1 (protocol 757 – 763). */
    FML3("\0FML3\0", 3);

    private final String marker;
    private final int majorVersion;

    FmlVersion(String marker, int majorVersion) {
        this.marker = marker;
        this.majorVersion = majorVersion;
    }

    public String marker() {
        return marker;
    }

    public int majorVersion() {
        return majorVersion;
    }

    public boolean isForge() {
        return this != NONE;
    }

    /**
     * Suggests the expected FML handshake version based on Minecraft protocol version.
     *
     * @param protocolVersion Minecraft protocol version number
     * @return {@link #FML2} for 1.13–1.17.1, {@link #FML3} for 1.18–1.20.1, otherwise {@link #NONE}
     */
    public static FmlVersion fromProtocolVersion(int protocolVersion) {
        if (protocolVersion >= 393 && protocolVersion <= 756) {
            return FML2;
        }
        if (protocolVersion >= 757 && protocolVersion <= 763) {
            return FML3;
        }
        return NONE;
    }

    public static FmlVersion fromMarkerToken(String token) {
        if (token == null) {
            return NONE;
        }
        return switch (token) {
            case "FML2" -> FML2;
            case "FML3" -> FML3;
            default -> NONE;
        };
    }
}
