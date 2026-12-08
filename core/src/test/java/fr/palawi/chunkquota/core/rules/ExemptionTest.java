package fr.palawi.chunkquota.core.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ExemptionTest {
    @Test
    void countsAPlainEntity() {
        Exemption none = Exemption.of(false, false, false, false, false);
        assertEquals(Exemption.NONE, none);
        assertFalse(none.exempt());
    }

    @Test
    void givesEachReason() {
        assertEquals(Exemption.NEVER_COUNTED, Exemption.of(true, false, false, false, false));
        assertEquals(Exemption.CUSTOM_NAME, Exemption.of(false, true, false, false, false));
        assertEquals(Exemption.TAMED, Exemption.of(false, false, true, false, false));
        assertEquals(Exemption.LEASHED, Exemption.of(false, false, false, true, false));
        assertEquals(Exemption.PLAYER_PASSENGER, Exemption.of(false, false, false, false, true));
        for (Exemption reason : Exemption.values()) {
            assertEquals(reason != Exemption.NONE, reason.exempt(), reason.name());
        }
    }

    @Test
    void givesTheFirstReasonWhenSeveralHold() {
        assertEquals(Exemption.NEVER_COUNTED, Exemption.of(true, true, true, true, true));
        assertEquals(Exemption.CUSTOM_NAME, Exemption.of(false, true, true, true, true));
        assertEquals(Exemption.LEASHED, Exemption.of(false, false, false, true, true));
        assertTrue(Exemption.of(false, false, false, false, true).exempt());
    }
}
