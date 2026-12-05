package de.keksuccino.drippyloadingscreen;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GameStartupLoadingStateTest {

    @Test
    void noLoadingScreenIsOpenBeforeTheFirstOneGetsCreated() {
        assertFalse(new GameStartupLoadingState().isStartupLoadingScreenOpen());
    }

    @Test
    void firstLoadingScreenIsTheStartupOneUntilItCloses() {
        GameStartupLoadingState state = new GameStartupLoadingState();
        state.onLoadingScreenCreated();
        assertTrue(state.isStartupLoadingScreenOpen());
        state.onLoadingScreenClosed();
        assertFalse(state.isStartupLoadingScreenOpen());
    }

    @Test
    void laterLoadingScreensBelongToResourceReloads() {
        GameStartupLoadingState state = new GameStartupLoadingState();
        state.onLoadingScreenCreated();
        state.onLoadingScreenClosed();
        state.onLoadingScreenCreated();
        assertFalse(state.isStartupLoadingScreenOpen());
        state.onLoadingScreenClosed();
        state.onLoadingScreenCreated();
        assertFalse(state.isStartupLoadingScreenOpen());
    }

    @Test
    void reloadThatReplacesTheOpenStartupLoadingScreenEndsTheStartup() {
        GameStartupLoadingState state = new GameStartupLoadingState();
        state.onLoadingScreenCreated();
        state.onLoadingScreenCreated();
        assertFalse(state.isStartupLoadingScreenOpen());
    }

}
