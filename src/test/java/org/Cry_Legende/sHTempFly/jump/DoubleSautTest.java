package org.Cry_Legende.sHTempFly.jump;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Lecture des paliers de droits du double saut. */
class DoubleSautTest {

    @Test
    void paliersDeDroits() {
        assertEquals(2, DoubleJump.parseTier("2"));
        assertEquals(10, DoubleJump.parseTier("10"));
        assertEquals(0, DoubleJump.parseTier("bypass"));
        assertEquals(0, DoubleJump.parseTier("infinite"));
        assertEquals(0, DoubleJump.parseTier("-3"));
        assertEquals(0, DoubleJump.parseTier(""));
    }
}
