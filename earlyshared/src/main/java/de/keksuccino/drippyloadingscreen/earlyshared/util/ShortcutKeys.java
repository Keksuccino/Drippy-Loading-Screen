package de.keksuccino.drippyloadingscreen.earlyshared.util;

import org.jetbrains.annotations.Nullable;

/**
 * Finds the key a keyboard shortcut like Ctrl + Z is meant for.<br>
 * GLFW reports keys by their position on a US keyboard, so on layouts like QWERTZ, AZERTY or Dvorak, the key with a "Z" on it is not GLFW's Z key.
 * Shortcuts follow the characters the keyboard layout puts on the keys instead, like the shortcuts of Windows, macOS and Linux do, and like Minecraft's
 * own shortcuts do since it reports keys through SDL.
 */
public final class ShortcutKeys {

    /** The characters GLFW has a key for. GLFW gives the printable keys of a US keyboard the ASCII code of their character, the uppercase one for letters. */
    private static final String KEY_CHARACTERS = " ',-./0123456789;=ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]`";
    /** The last printable key of GLFW ({@code GLFW_KEY_WORLD_2}). Keys after it, like the ones of the numpad, keep their key. */
    private static final int LAST_PRINTABLE_KEY = 162;

    private ShortcutKeys() {
    }

    /**
     * The GLFW key to check shortcuts against.
     *
     * @param key The pressed GLFW key, which stands for a position on a US keyboard.
     * @param keyName What the keyboard layout puts on the key, as {@code glfwGetKeyName} reports it.
     * @return The GLFW key of the character the keyboard layout puts on the key. A key keeps its own key when GLFW has no key for its character, so
     *         letter shortcuts on layouts without Latin letters, like Cyrillic or Greek ones, use the key positions of a US keyboard, the same way the
     *         shortcuts of the operating system do.
     */
    public static int resolve(int key, @Nullable String keyName) {
        if (key < ' ' || key > LAST_PRINTABLE_KEY || keyName == null || keyName.length() != 1) {
            return key;
        }
        char character = keyName.charAt(0);
        if (character >= 'a' && character <= 'z') {
            character = (char) (character - ('a' - 'A'));
        }
        return (KEY_CHARACTERS.indexOf(character) >= 0) ? character : key;
    }

}
