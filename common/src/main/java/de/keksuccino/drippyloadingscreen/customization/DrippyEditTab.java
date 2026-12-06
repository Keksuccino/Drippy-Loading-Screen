package de.keksuccino.drippyloadingscreen.customization;

import com.mojang.blaze3d.systems.RenderSystem;
import de.keksuccino.drippyloadingscreen.DrippyEvents;
import de.keksuccino.drippyloadingscreen.DrippyLoadingScreen;
import de.keksuccino.drippyloadingscreen.DrippyUtils;
import de.keksuccino.drippyloadingscreen.platform.Services;
import de.keksuccino.fancymenu.customization.overlay.CustomizationOverlay;
import de.keksuccino.fancymenu.customization.overlay.ScreenOverlays;
import de.keksuccino.fancymenu.util.LocalizationUtils;
import de.keksuccino.fancymenu.util.ScreenUtils;
import de.keksuccino.fancymenu.util.cycle.CommonCycles;
import de.keksuccino.fancymenu.util.rendering.RenderingUtils;
import de.keksuccino.fancymenu.util.rendering.gui.GuiGraphics;
import de.keksuccino.fancymenu.util.rendering.gui.Renderable;
import de.keksuccino.fancymenu.util.rendering.ui.UIBase;
import de.keksuccino.fancymenu.util.rendering.ui.contextmenu.v2.ContextMenu;
import de.keksuccino.fancymenu.util.rendering.ui.contextmenu.v2.ContextMenuHandler;
import de.keksuccino.fancymenu.util.rendering.ui.dialog.Dialogs;
import de.keksuccino.fancymenu.util.rendering.ui.dialog.message.MessageDialogStyle;
import de.keksuccino.fancymenu.util.rendering.ui.pipwindow.PiPWindowHandler;
import de.keksuccino.fancymenu.util.rendering.ui.screen.ScreenOverlayHandler;
import de.keksuccino.fancymenu.util.rendering.ui.tooltip.TooltipHandler;
import de.keksuccino.fancymenu.util.rendering.ui.tooltip.UITooltip;
import de.keksuccino.fancymenu.util.rendering.ui.widget.button.ExtendedButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The tab in the top-left corner of the {@link TitleScreen} that opens the menu of Drippy.<br>
 * It is a FancyMenu screen overlay instead of a widget of the screen, so elements of FancyMenu layouts can't cover it or take its clicks.
 */
public class DrippyEditTab extends ExtendedButton implements Renderable {

    private static final ResourceLocation EDIT_BUTTON_TEXTURE = new ResourceLocation("drippyloadingscreen", "textures/edit_button.png");
    private static final int MENU_X = 10;
    private static final int MENU_Y = 70;

    @Nullable
    private ContextMenu menu;
    private boolean menuOpenOnLastRender = false;

    private DrippyEditTab() {
        super(-30, 40, 80, 40, Component.empty(), button -> ((DrippyEditTab) button).onPressTab());
        UIBase.applyDefaultWidgetSkinTo(this);
    }

    /**
     * Puts a new tab in the overlay slot of Drippy, replacing the tab of the last call.<br>
     * Call it on every init of the {@link TitleScreen}, so the tab uses the current UI theme of FancyMenu, because widgets only read it when they get created.
     */
    public static void registerOverlay() {
        // FancyMenu keeps placeholder slots free for addons. Overlays render in slot order and get input in reverse order, so this slot puts the tab
        // above the screen and its layout elements, but below the PiP windows, menu bar, context menus and tooltips of FancyMenu.
        long overlayId = ScreenOverlays.PLACEHOLDER_10;
        ScreenOverlayHandler.INSTANCE.addOverlayWithId(overlayId, new DrippyEditTab());
        ScreenOverlayHandler.INSTANCE.setVisibilityControllerFor(overlayId, DrippyEditTab::isShownOn);
        ScreenOverlayHandler.INSTANCE.setInputConsumptionControllerFor(overlayId, screen -> !PiPWindowHandler.INSTANCE.isForceFocusWindowOpen());
    }

    /**
     * While no screen is open, like in worlds, FancyMenu doesn't render its screen overlays, but still sends them input without asking their
     * visibility controllers. So the input methods of the tab check this too, or the tab would take input there while it's hidden.
     */
    private static boolean isShownOn(@Nullable Screen screen) {
        return (screen instanceof TitleScreen) && CustomizationOverlay.isOverlayVisible(screen);
    }

    @Override
    public void render(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partial) {

        this.alpha = 1.0F;

        var menuBar = CustomizationOverlay.getCurrentMenuBarInstance();
        if (!this.isMenuOpen() && ((menuBar == null) || !menuBar.isUserNavigatingInMenuBar())) {
            TooltipHandler.INSTANCE.addRenderTickTooltip(UITooltip.of(LocalizationUtils.splitLocalizedLines("drippyloadingscreen.edit_loading_screen.desc")), () -> this.isHovered);
        }
        this.setX((this.isHoveredOrFocused() || this.isMenuOpen()) ? -20 : -30);

        super.render(graphics, mouseX, mouseY, partial);
        RenderSystem.enableBlend();
        RenderingUtils.resetShaderColor(graphics);
        graphics.blit(EDIT_BUTTON_TEXTURE, this.getX(), this.getY(), 0.0f, 0.0f, this.getWidth(), this.getHeight(), this.getWidth(), this.getHeight());
        RenderingUtils.resetShaderColor(graphics);

        this.menuOpenOnLastRender = this.isMenuOpen();

    }

    @Override
    protected void renderBackground(@NotNull GuiGraphics graphics, float partial) {
        // Keeps the tab highlighted while its menu is open
        boolean hovered = this.isHovered;
        if (this.isMenuOpen()) this.isHovered = true;
        super.renderBackground(graphics, partial);
        this.isHovered = hovered;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return isShownOn(ScreenUtils.getScreen()) && super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Vanilla buttons react to Enter and Space without checking their focus, because screens only send keys to their focused widget.
        // FancyMenu sends keys to all of its screen overlays before the screen gets them, so without the focus check, the tab would take
        // these keys from the focused widget of the screen, and from the game in worlds.
        return this.isFocused() && isShownOn(ScreenUtils.getScreen()) && super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        // Vanilla widgets take every left-button drag, because screens only send drags to the widget the drag started on.
        // FancyMenu sends the drags of a press that started on one of its screen overlays straight to that overlay, and all other drags
        // to every overlay, so the tab has to ignore them, or the screen would never get them. The tab has no drag behavior anyway.
        return false;
    }

    private void onPressTab() {
        // ContextMenuHandler gets mouse input before this tab and closes the open menu on every click outside the menu, also on clicks on this tab.
        // So the menu state of the last frame tells if a click on the tab should close the menu (already done by the handler) or open it.
        if (this.menuOpenOnLastRender) return;
        this.menu = buildMenu();
        ContextMenuHandler.INSTANCE.setAndOpen(this.menu, MENU_X, MENU_Y);
    }

    private boolean isMenuOpen() {
        return (this.menu != null) && this.menu.isOpen();
    }

    @NotNull
    private static ContextMenu buildMenu() {

        ContextMenu menu = new ContextMenu()
                .setForceUIScale(true);

        menu.addClickableEntry("customize_loading_screen", Component.translatable("drippyloadingscreen.settings.customize_loading_screen"), (contextMenu, entry) -> {
            DrippyUtils.drippyCustomizationEntered = true;
            Minecraft.getInstance().setScreen(new DrippyOverlayScreen());
        }).setIcon(ContextMenu.IconFactory.getIcon("edit"));

        if (Services.PLATFORM.getPlatformName().equalsIgnoreCase("neoforge")) {

            menu.addClickableEntry("customize_early_loading_screen", Component.translatable("drippyloadingscreen.settings.customize_early_loading_screen"), (contextMenu, entry) -> {
                        if (DrippyLoadingScreen.isEarlyLoadingModulePresent()) {
                            Screen s = DrippyEvents.earlyLoadingEditorScreenSupplier.get();
                            if (s != null) Minecraft.getInstance().setScreen(s);
                        } else {
                            Screen current = Minecraft.getInstance().screen;
                            Dialogs.openMessageWithCallback(Component.translatable("drippyloadingscreen.settings.customize_early_loading_screen.module_missing"), MessageDialogStyle.ERROR, aBoolean -> {
                                Minecraft.getInstance().setScreen(current);
                            });
                        }
                    }).setIcon(ContextMenu.IconFactory.getIcon("edit"))
                    .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(Component.translatable("drippyloadingscreen.settings.customize_early_loading_screen.desc")));

        }

        menu.addSeparatorEntry("separator_after_customize");

        menu.addValueCycleEntry("allow_universal_layouts",
                        CommonCycles.cycleEnabledDisabled("drippyloadingscreen.settings.allow_universal", DrippyLoadingScreen.getOptions().allowUniversalLayouts.getValue())
                                .addCycleListener(value -> DrippyLoadingScreen.getOptions().allowUniversalLayouts.setValue(value.getAsBoolean())))
                .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(LocalizationUtils.splitLocalizedLines("drippyloadingscreen.settings.allow_universal.desc")))
                .setIcon(ContextMenu.IconFactory.getIcon("layout"));

        menu.addValueCycleEntry("wait_for_textures_in_loading",
                        CommonCycles.cycleEnabledDisabled("drippyloadingscreen.settings.wait_for_textures_in_loading", DrippyLoadingScreen.getOptions().waitForTexturesInLoading.getValue())
                                .addCycleListener(value -> DrippyLoadingScreen.getOptions().waitForTexturesInLoading.setValue(value.getAsBoolean())))
                .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(LocalizationUtils.splitLocalizedLines("drippyloadingscreen.settings.wait_for_textures_in_loading.desc")))
                .setIcon(ContextMenu.IconFactory.getIcon("timer"));

        menu.addValueCycleEntry("early_fade_out_elements",
                        CommonCycles.cycleEnabledDisabled("drippyloadingscreen.settings.early_fade_out_elements", DrippyLoadingScreen.getOptions().earlyFadeOutElements.getValue())
                                .addCycleListener(value -> DrippyLoadingScreen.getOptions().earlyFadeOutElements.setValue(value.getAsBoolean())))
                .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(LocalizationUtils.splitLocalizedLines("drippyloadingscreen.settings.early_fade_out_elements.desc")));

        menu.addValueCycleEntry("fade_out_loading_screen",
                        CommonCycles.cycleEnabledDisabled("drippyloadingscreen.settings.fade_out_loading_screen", DrippyLoadingScreen.getOptions().fadeInOutLoadingScreen.getValue())
                                .addCycleListener(value -> DrippyLoadingScreen.getOptions().fadeInOutLoadingScreen.setValue(value.getAsBoolean())))
                .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(LocalizationUtils.splitLocalizedLines("drippyloadingscreen.settings.fade_out_loading_screen.desc")));

        return menu;

    }

}
