package de.keksuccino.drippyloadingscreen;

/**
 * Knows if the loading screen that is open right now is the one that shows while the game starts.<br>
 * The game opens its very first loading screen while starting, so every later one belongs to a resource reload (F3 + T, resource pack changes and so on).
 */
public final class GameStartupLoadingState {

    public static final GameStartupLoadingState INSTANCE = new GameStartupLoadingState();

    private boolean firstLoadingScreenCreated = false;
    private boolean startupLoadingScreenOpen = false;

    GameStartupLoadingState() {
    }

    /**
     * Needs to get called every time a new loading screen gets created, before its layout gets initialized.
     */
    public void onLoadingScreenCreated() {
        this.startupLoadingScreenOpen = !this.firstLoadingScreenCreated;
        this.firstLoadingScreenCreated = true;
    }

    /**
     * Needs to get called when the open loading screen closes.
     */
    public void onLoadingScreenClosed() {
        this.startupLoadingScreenOpen = false;
    }

    /**
     * If the loading screen that shows while the game starts is open right now.
     */
    public boolean isStartupLoadingScreenOpen() {
        return this.startupLoadingScreenOpen;
    }

}
