package dev.legate.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.legate.common.protocol.FmlMarkerCodec;
import dev.legate.common.protocol.FmlVersion;
import org.junit.jupiter.api.Test;

class FmlMarkerCodecTest {
    @Test
    void parsesVanillaAddress() {
        var parsed = FmlMarkerCodec.parse("play.example.com");
        assertEquals("play.example.com", parsed.cleanHost());
        assertEquals(FmlVersion.NONE, parsed.fmlVersion());
        assertFalse(parsed.isForge());
    }

    @Test
    void parsesFml2AndFml3Markers() {
        var fml2 = FmlMarkerCodec.parse("mc.example.com\0FML2\0");
        assertEquals("mc.example.com", fml2.cleanHost());
        assertEquals(FmlVersion.FML2, fml2.fmlVersion());
        assertTrue(fml2.isForge());

        var fml3 = FmlMarkerCodec.parse("mc.example.com\0FML3\0");
        assertEquals("mc.example.com", fml3.cleanHost());
        assertEquals(FmlVersion.FML3, fml3.fmlVersion());
        assertTrue(fml3.isForge());
    }

    @Test
    void stripsAndPreservesUnrelatedMetadata() {
        String raw = "mc.example.com\01.2.3.4\0FML3\0custom";
        assertEquals("mc.example.com\01.2.3.4\0custom", FmlMarkerCodec.stripFmlMarker(raw));
        assertEquals("mc.example.com", FmlMarkerCodec.stripFmlMarker("mc.example.com\0FML2\0"));
    }

    @Test
    void withFmlMarkerIsIdempotent() {
        String once = FmlMarkerCodec.withFmlMarker("mc.example.com", FmlVersion.FML3);
        String twice = FmlMarkerCodec.withFmlMarker(once, FmlVersion.FML3);
        assertEquals("mc.example.com\0FML3\0", once);
        assertEquals(once, twice);
        assertEquals("mc.example.com\0FML2\0", FmlMarkerCodec.withFmlMarker(once, FmlVersion.FML2));
        assertEquals("mc.example.com", FmlMarkerCodec.withFmlMarker(once, FmlVersion.NONE));
    }

    @Test
    void mapsProtocolVersionsToExpectedFmlVersion() {
        assertEquals(FmlVersion.FML2, FmlVersion.fromProtocolVersion(393)); // 1.13
        assertEquals(FmlVersion.FML2, FmlVersion.fromProtocolVersion(754)); // 1.16.5
        assertEquals(FmlVersion.FML2, FmlVersion.fromProtocolVersion(756)); // 1.17.1
        assertEquals(FmlVersion.FML3, FmlVersion.fromProtocolVersion(757)); // 1.18
        assertEquals(FmlVersion.FML3, FmlVersion.fromProtocolVersion(763)); // 1.20.1
        assertEquals(FmlVersion.NONE, FmlVersion.fromProtocolVersion(764)); // 1.20.2+
    }
}
