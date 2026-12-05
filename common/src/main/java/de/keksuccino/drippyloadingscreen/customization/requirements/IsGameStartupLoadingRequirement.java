package de.keksuccino.drippyloadingscreen.customization.requirements;

import de.keksuccino.drippyloadingscreen.GameStartupLoadingState;
import de.keksuccino.fancymenu.customization.requirement.Requirement;
import de.keksuccino.fancymenu.util.rendering.ui.screen.texteditor.TextEditorFormattingRule;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * Met while the loading screen that shows during the game start is open, so layouts and elements can be different for the game start
 * and for resource reloads. The "Opposite" mode of FancyMenu's requirements turns it into a check for resource reloads.
 */
public class IsGameStartupLoadingRequirement extends Requirement {

    public IsGameStartupLoadingRequirement() {
        super("drippy_is_game_startup_loading");
    }

    @Override
    public boolean hasValue() {
        return false;
    }

    @Override
    public boolean isRequirementMet(@Nullable String value) {
        return GameStartupLoadingState.INSTANCE.isStartupLoadingScreenOpen();
    }

    @Override
    public @NotNull Component getDisplayName() {
        return Component.translatable("drippyloadingscreen.requirements.is_game_startup_loading");
    }

    @Override
    public Component getDescription() {
        return Component.translatable("drippyloadingscreen.requirements.is_game_startup_loading.desc");
    }

    @Override
    public String getCategory() {
        return I18n.get("fancymenu.requirements.categories.client");
    }

    @Override
    public Component getValueDisplayName() {
        return null;
    }

    @Override
    public String getValuePreset() {
        return null;
    }

    @Override
    public List<TextEditorFormattingRule> getValueFormattingRules() {
        return null;
    }

}
