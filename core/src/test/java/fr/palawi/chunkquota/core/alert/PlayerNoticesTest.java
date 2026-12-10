package fr.palawi.chunkquota.core.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlayerNoticesTest {
    private static final UUID ALEX = UUID.fromString("6f1c3e0a-0000-4000-8000-000000000001");
    private static final UUID STEVE = UUID.fromString("6f1c3e0a-0000-4000-8000-000000000002");

    private final PlayerNotices notices = new PlayerNotices(40);

    @Test
    void aSecondMessageWithinTheGapIsDropped() {
        assertTrue(notices.send(ALEX, 100));
        assertFalse(notices.send(ALEX, 139));
        assertTrue(notices.send(ALEX, 140));
    }

    @Test
    void aDroppedMessageDoesNotMoveTheGap() {
        assertTrue(notices.send(ALEX, 100));
        assertFalse(notices.send(ALEX, 130));
        assertTrue(notices.send(ALEX, 140));
    }

    @Test
    void eachPlayerHasTheirOwnGap() {
        assertTrue(notices.send(ALEX, 100));
        assertTrue(notices.send(STEVE, 101));
    }

    @Test
    void forgetsThePlayersWhoseGapEnded() {
        assertTrue(notices.send(ALEX, 100));
        assertTrue(notices.send(STEVE, 120));
        assertEquals(2, notices.tracked());
        assertFalse(notices.send(STEVE, 140));
        assertEquals(1, notices.tracked());
    }

    @Test
    void aNegativeGapIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new PlayerNotices(-1));
    }
}
