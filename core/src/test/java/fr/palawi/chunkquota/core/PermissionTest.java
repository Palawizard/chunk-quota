package fr.palawi.chunkquota.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class PermissionTest {
    @Test
    void theNodesAreTheOnesOfTheSpec() {
        assertEquals(
                List.of(
                        "chunkquota.alerts",
                        "chunkquota.bypass",
                        "chunkquota.command.status",
                        "chunkquota.command.list",
                        "chunkquota.command.here",
                        "chunkquota.command.tp",
                        "chunkquota.command.show",
                        "chunkquota.command.alerts",
                        "chunkquota.command.reload",
                        "chunkquota.command.top"),
                Arrays.stream(Permission.values()).map(Permission::node).toList());
    }

    @Test
    void onlyReloadNeedsOpLevelThree() {
        for (Permission permission : Permission.values()) {
            assertEquals(permission == Permission.COMMAND_RELOAD ? 3 : 2, permission.opLevel(), permission.node());
        }
    }
}
