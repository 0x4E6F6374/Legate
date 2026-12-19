package dev.legate.common;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.legate.common.config.LegateConfig;
import dev.legate.common.protocol.FmlVersion;
import dev.legate.common.protocol.ServerFlavor;
import dev.legate.common.session.SwitchPlan;
import java.util.List;
import org.junit.jupiter.api.Test;

class SwitchPlanTest {
    private static final LegateConfig CONFIG = new LegateConfig(
            false,
            10_000L,
            8_000L,
            2 * 1024 * 1024,
            List.of("forge-*"),
            List.of("lobby"),
            LegateConfig.Messages.defaults()
    );

    @Test
    void vanillaClientsAlwaysPassthrough() {
        assertEquals(
                SwitchPlan.PASSTHROUGH,
                SwitchPlan.decide(FmlVersion.NONE, ServerFlavor.VANILLA, ServerFlavor.FML3, "forge-1", true, CONFIG)
        );
    }

    @Test
    void handlesInitialAndSwitchMatrixForForgeClients() {
        assertEquals(
                SwitchPlan.INITIAL_FORGE_LOGIN,
                SwitchPlan.decide(FmlVersion.FML3, ServerFlavor.UNKNOWN, ServerFlavor.FML3, "forge-1", false, CONFIG)
        );
        assertEquals(
                SwitchPlan.FORGE_TO_FORGE_RESET,
                SwitchPlan.decide(FmlVersion.FML3, ServerFlavor.FML3, ServerFlavor.FML3, "forge-2", true, CONFIG)
        );
        assertEquals(
                SwitchPlan.FORGE_TO_VANILLA,
                SwitchPlan.decide(FmlVersion.FML3, ServerFlavor.FML3, ServerFlavor.VANILLA, "lobby", true, CONFIG)
        );
        assertEquals(
                SwitchPlan.VANILLA_TO_FORGE,
                SwitchPlan.decide(FmlVersion.FML3, ServerFlavor.VANILLA, ServerFlavor.FML3, "forge-2", true, CONFIG)
        );
    }
}
