package dev.legate.common.spi;

import java.util.List;

/**
 * Snapshot of runtime adapter health and version metadata for {@code /legate status}.
 */
public record AdapterDiagnostics(
        PlatformFlavor flavor,
        String proxyName,
        String proxyVersion,
        String proxyVendor,
        String adapterClass,
        PlatformCapabilities capabilities,
        List<String> notes
) {
    public AdapterDiagnostics {
        notes = List.copyOf(notes);
    }
}
