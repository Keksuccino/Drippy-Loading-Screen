package de.keksuccino.drippyloadingscreen.customization.requirements;

import de.keksuccino.fancymenu.customization.requirement.RequirementRegistry;

public class Requirements {

    public static final IsGameStartupLoadingRequirement IS_GAME_STARTUP_LOADING = new IsGameStartupLoadingRequirement();

    public static void registerAll() {

        RequirementRegistry.register(IS_GAME_STARTUP_LOADING);

    }

}
