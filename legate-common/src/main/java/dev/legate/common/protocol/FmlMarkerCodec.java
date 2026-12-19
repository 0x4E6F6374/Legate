package dev.legate.common.protocol;

import java.util.Objects;

/**
 * Parses, appends, and strips Forge {@code \0FML2\0} / {@code \0FML3\0} handshake markers
 * while preserving any unrelated NUL-delimited metadata (e.g., BungeeCord/proxy segments).
 */
public final class FmlMarkerCodec {
    public static final String FML2_TOKEN = "FML2";
    public static final String FML3_TOKEN = "FML3";

    private FmlMarkerCodec() {
    }

    public record ParsedAddress(String cleanHost, FmlVersion fmlVersion, String rawAddress) {
        public boolean isForge() {
            return fmlVersion.isForge();
        }
    }

    /**
     * Parses a handshake serverAddress string and detects any embedded FML2/FML3 marker.
     */
    public static ParsedAddress parse(String rawAddress) {
        Objects.requireNonNull(rawAddress, "rawAddress");
        int firstNul = rawAddress.indexOf('\0');
        if (firstNul < 0) {
            return new ParsedAddress(rawAddress, FmlVersion.NONE, rawAddress);
        }

        String host = rawAddress.substring(0, firstNul);
        FmlVersion detected = FmlVersion.NONE;
        String[] segments = rawAddress.substring(firstNul + 1).split("\0");
        for (String segment : segments) {
            if (FML3_TOKEN.equals(segment)) {
                detected = FmlVersion.FML3;
                break;
            }
            if (FML2_TOKEN.equals(segment)) {
                detected = FmlVersion.FML2;
            }
        }
        return new ParsedAddress(host, detected, rawAddress);
    }

    /**
     * Removes any FML2/FML3 marker segments while preserving the host and other metadata segments.
     */
    public static String stripFmlMarker(String rawAddress) {
        Objects.requireNonNull(rawAddress, "rawAddress");
        int firstNul = rawAddress.indexOf('\0');
        if (firstNul < 0) {
            return rawAddress;
        }

        String host = rawAddress.substring(0, firstNul);
        String tail = rawAddress.substring(firstNul + 1);
        String[] segments = tail.split("\0", -1);

        StringBuilder out = new StringBuilder(host);
        boolean appendedAny = false;
        for (int i = 0; i < segments.length; i++) {
            String seg = segments[i];
            if (FML2_TOKEN.equals(seg) || FML3_TOKEN.equals(seg)) {
                continue;
            }
            // Skip trailing empty segment left by stripped "\0FMLx\0"
            if (seg.isEmpty() && i == segments.length - 1 && !appendedAny) {
                continue;
            }
            if (!seg.isEmpty()) {
                out.append('\0').append(seg);
                appendedAny = true;
            }
        }
        return out.toString();
    }

    /**
     * Ensures the given address carries exactly the requested FML marker (or none if
     * {@link FmlVersion#NONE}). This operation is idempotent.
     */
    public static String withFmlMarker(String rawAddress, FmlVersion version) {
        Objects.requireNonNull(rawAddress, "rawAddress");
        Objects.requireNonNull(version, "version");

        String stripped = stripFmlMarker(rawAddress);
        if (!version.isForge()) {
            return stripped;
        }
        return stripped + version.marker();
    }
}
