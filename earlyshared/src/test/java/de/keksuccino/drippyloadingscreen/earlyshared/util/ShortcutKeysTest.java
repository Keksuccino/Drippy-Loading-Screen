package de.keksuccino.drippyloadingscreen.earlyshared.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ShortcutKeysTest {

    // GLFW keys, which stand for the key positions of a US keyboard
    private static final int KEY_COMMA = 44;
    private static final int KEY_SLASH = 47;
    private static final int KEY_1 = 49;
    private static final int KEY_SEMICOLON = 59;
    private static final int KEY_A = 65;
    private static final int KEY_I = 73;
    private static final int KEY_M = 77;
    private static final int KEY_Q = 81;
    private static final int KEY_T = 84;
    private static final int KEY_W = 87;
    private static final int KEY_Y = 89;
    private static final int KEY_Z = 90;
    private static final int KEY_RIGHT = 262;
    private static final int KEY_KP_1 = 321;

    @Test
    void qwertyKeysStayTheSame() {
        assertEquals(KEY_Z, ShortcutKeys.resolve(KEY_Z, "z"));
        assertEquals(KEY_Y, ShortcutKeys.resolve(KEY_Y, "y"));
    }

    @Test
    void qwertzSwapsZAndY() {
        assertEquals(KEY_Z, ShortcutKeys.resolve(KEY_Y, "z"));
        assertEquals(KEY_Y, ShortcutKeys.resolve(KEY_Z, "y"));
    }

    @Test
    void azertyLettersFollowTheLayout() {
        assertEquals(KEY_Z, ShortcutKeys.resolve(KEY_W, "z"));
        assertEquals(KEY_A, ShortcutKeys.resolve(KEY_Q, "a"));
        assertEquals(KEY_Q, ShortcutKeys.resolve(KEY_A, "q"));
        assertEquals(KEY_COMMA, ShortcutKeys.resolve(KEY_M, ","), "the key with a comma on it is no M key anymore");
        assertEquals(KEY_M, ShortcutKeys.resolve(KEY_SEMICOLON, "m"));
    }

    @Test
    void dvorakLettersOnPunctuationKeysWork() {
        assertEquals(KEY_Z, ShortcutKeys.resolve(KEY_SLASH, "z"));
        assertEquals(KEY_Y, ShortcutKeys.resolve(KEY_T, "y"));
        assertEquals(KEY_SEMICOLON, ShortcutKeys.resolve(KEY_Z, ";"), "the key at the Z position of a US keyboard has no Z on Dvorak");
    }

    @Test
    void layoutsWithoutLatinLettersUseUsKeyPositions() {
        assertEquals(KEY_Z, ShortcutKeys.resolve(KEY_Z, "я"));
        assertEquals(KEY_Y, ShortcutKeys.resolve(KEY_Y, "н"));
        assertEquals(KEY_Z, ShortcutKeys.resolve(KEY_Z, "ζ"));
    }

    @Test
    void charactersWithoutGlfwKeyKeepTheirKey() {
        assertEquals(KEY_1, ShortcutKeys.resolve(KEY_1, "&"), "the number row of AZERTY keyboards still works like numbers");
        assertEquals(KEY_SEMICOLON, ShortcutKeys.resolve(KEY_SEMICOLON, "ö"));
        assertEquals(KEY_I, ShortcutKeys.resolve(KEY_I, "ı"), "the uppercase of the Turkish dotless i is an ASCII I, which must not count");
    }

    @Test
    void uppercaseKeyNamesWork() {
        assertEquals(KEY_Z, ShortcutKeys.resolve(KEY_Y, "Z"));
    }

    @Test
    void keysWithoutUsableNameKeepTheirKey() {
        assertEquals(KEY_Z, ShortcutKeys.resolve(KEY_Z, null));
        assertEquals(KEY_Z, ShortcutKeys.resolve(KEY_Z, ""));
        assertEquals(KEY_Z, ShortcutKeys.resolve(KEY_Z, "ab"));
        assertEquals(KEY_RIGHT, ShortcutKeys.resolve(KEY_RIGHT, null));
    }

    @Test
    void numpadKeysKeepTheirKey() {
        assertEquals(KEY_KP_1, ShortcutKeys.resolve(KEY_KP_1, "1"));
    }

}
