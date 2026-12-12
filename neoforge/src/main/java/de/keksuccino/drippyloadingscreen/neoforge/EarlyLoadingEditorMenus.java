package de.keksuccino.drippyloadingscreen.neoforge;

import de.keksuccino.drippyloadingscreen.DrippyLoadingScreen;
import de.keksuccino.drippyloadingscreen.Options;
import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingSettings;
import de.keksuccino.drippyloadingscreen.earlyshared.options.WatermarkCorner;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingColors;
import de.keksuccino.drippyloadingscreen.neoforge.EarlyLoadingEditorCanvas.EditorTexture;
import de.keksuccino.fancymenu.util.MathUtils;
import de.keksuccino.fancymenu.util.cycle.CommonCycles;
import de.keksuccino.fancymenu.util.file.FileFilter;
import de.keksuccino.fancymenu.util.file.type.FileMediaType;
import de.keksuccino.fancymenu.util.file.type.groups.FileTypeGroup;
import de.keksuccino.fancymenu.util.file.type.types.FileTypes;
import de.keksuccino.fancymenu.util.file.type.types.ImageFileType;
import de.keksuccino.fancymenu.util.input.TextValidators;
import de.keksuccino.fancymenu.util.rendering.DrawableColor;
import de.keksuccino.fancymenu.util.rendering.ui.UIBase;
import de.keksuccino.fancymenu.util.rendering.ui.contextmenu.v2.ContextMenu;
import de.keksuccino.fancymenu.util.rendering.ui.contextmenu.v2.ContextMenuUtils;
import de.keksuccino.fancymenu.util.rendering.ui.dialog.Dialogs;
import de.keksuccino.fancymenu.util.rendering.ui.dialog.message.MessageDialogStyle;
import de.keksuccino.fancymenu.util.rendering.ui.icon.MaterialIcons;
import de.keksuccino.fancymenu.util.rendering.ui.pipwindow.PiPWindow;
import de.keksuccino.fancymenu.util.rendering.ui.pipwindow.PiPWindowHandler;
import de.keksuccino.fancymenu.util.rendering.ui.screen.ColorPickerWindowBody;
import de.keksuccino.fancymenu.util.rendering.ui.screen.TextInputWindowBody;
import de.keksuccino.fancymenu.util.rendering.ui.screen.resource.ResourceChooserWindowBody;
import de.keksuccino.fancymenu.util.rendering.ui.tooltip.UITooltip;
import de.keksuccino.fancymenu.util.resource.ResourceSupplier;
import de.keksuccino.fancymenu.util.resource.resources.texture.ITexture;
import net.minecraft.client.input.InputQuirks;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Builds the context menus of {@link EarlyLoadingEditorScreen}, which configure the elements of the early loading screen.
 */
final class EarlyLoadingEditorMenus {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final String KEY_PREFIX = "drippyloadingscreen.early_loading.context.";
    private static final FileFilter PNG_APNG_FILE_FILTER = file -> {
        if (file.isDirectory()) {
            return true;
        }
        String name = file.getName().toLowerCase(Locale.ROOT);
        return name.endsWith(".png") || name.endsWith(".apng");
    };
    private static final FileTypeGroup<ImageFileType> PNG_APNG_FILE_TYPES = FileTypeGroup.of(FileTypes.PNG_IMAGE, FileTypes.APNG_IMAGE);
    private static final double TEXT_SCALE_STEP = 0.05D;

    private final EarlyLoadingEditorScreen editor;

    EarlyLoadingEditorMenus(@NotNull EarlyLoadingEditorScreen editor) {
        this.editor = editor;
    }

    ContextMenu createBackgroundContextMenu() {

        ContextMenu menu = new ContextMenu().setForceUIScale(true);
        Options options = DrippyLoadingScreen.getOptions();

        addImageChooserEntry(menu, "background_set_image", Component.translatable(KEY_PREFIX + "background.set_image"), options.earlyLoadingBackgroundTexturePath);
        menu.addValueCycleEntry("background_preserve_aspect_ratio",
                CommonCycles.cycleEnabledDisabled(KEY_PREFIX + "background.preserve_aspect_ratio", options.earlyLoadingBackgroundPreserveAspectRatio.getValue())
                        .addCycleListener(value -> this.editor.applyOptionChange(() -> options.earlyLoadingBackgroundPreserveAspectRatio.setValue(value.getAsBoolean()))));
        addColorInputEntry(menu, "background_color", Component.translatable(KEY_PREFIX + "background.color"), options.earlyLoadingBackgroundColor, true)
                .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(Component.translatable(KEY_PREFIX + "background.color.desc")));

        menu.addSeparatorEntry("separator_after_background");

        ContextMenu windowSizeMenu = new ContextMenu();
        menu.addSubMenuEntry("background_window_size", Component.translatable(KEY_PREFIX + "background.window_size"), windowSizeMenu);
        addIntegerInputEntry(windowSizeMenu, "background_window_width", Component.translatable(KEY_PREFIX + "common.width"), options.earlyLoadingWindowWidth);
        addIntegerInputEntry(windowSizeMenu, "background_window_height", Component.translatable(KEY_PREFIX + "common.height"), options.earlyLoadingWindowHeight);
        addStringInputEntry(menu, "background_window_title", Component.translatable(KEY_PREFIX + "background.window_title"), options.earlyLoadingWindowTitle);

        menu.addSeparatorEntry("separator_before_undo");

        menu.addClickableEntry("undo", Component.translatable("fancymenu.editor.edit.undo"), (contextMenu, entry) -> this.editor.undo())
                .addIsActiveSupplier((contextMenu, entry) -> this.editor.canUndo())
                .setShortcutTextSupplier((contextMenu, entry) -> Component.translatable("fancymenu.editor.shortcuts.undo"))
                .setIcon(MaterialIcons.UNDO);
        menu.addClickableEntry("redo", Component.translatable("fancymenu.editor.edit.redo"), (contextMenu, entry) -> this.editor.redo())
                .addIsActiveSupplier((contextMenu, entry) -> this.editor.canRedo())
                .setShortcutTextSupplier((contextMenu, entry) -> Component.translatable("fancymenu.editor.shortcuts.redo"))
                .setIcon(MaterialIcons.REDO);

        menu.addSeparatorEntry("separator_before_reset_all");

        menu.addClickableEntry("reset_all", Component.translatable(KEY_PREFIX + "background.reset_all"), (contextMenu, entry) -> {
            contextMenu.closeMenuChain();
            Component undoShortcut = Component.translatable(InputQuirks.REPLACE_CTRL_KEY_WITH_CMD_KEY ? "drippyloadingscreen.early_loading.editor.undo_shortcut.macos" : "drippyloadingscreen.early_loading.editor.undo_shortcut");
            Dialogs.openMessageWithCallback(Component.translatable(KEY_PREFIX + "background.reset_all.confirm", undoShortcut), MessageDialogStyle.WARNING, confirmed -> {
                if (confirmed) {
                    this.editor.resetAllOptions();
                }
            });
        }).setIcon(MaterialIcons.RESTART_ALT);

        return menu;

    }

    ContextMenu createLogoContextMenu() {

        ContextMenu menu = new ContextMenu().setForceUIScale(true);
        Options.EarlyImageOptions logo = DrippyLoadingScreen.getOptions().earlyLoadingLogo;

        addImageChooserEntry(menu, "logo_set_image", Component.translatable(KEY_PREFIX + "logo.set_image"), logo.texturePath());

        menu.addSeparatorEntry("separator_after_image");

        addVanillaSizeEntry(menu, "logo_vanilla_size", logo.width(), logo.height(), () -> {
            EarlyLoadingLayout layout = this.editor.layout();
            return (layout != null) ? layout.logo() : null;
        });
        addSizeAndOffsetEntries(menu, "logo", KEY_PREFIX + "logo.size", KEY_PREFIX + "logo.offset", logo.width(), logo.height(), logo.offsetX(), logo.offsetY(), () -> isCustomSize(logo.width(), logo.height()));
        addResetPlacementEntry(menu, "logo_reset_placement", EarlyLoadingEditorScreen.SelectableElement.LOGO);

        menu.addSeparatorEntry("separator_after_offset");

        addHideEntry(menu, "logo_hide", logo.hidden());

        menu.addSeparatorEntry("logo_separator_before_restore_aspect");
        menu.addClickableEntry("logo_restore_aspect", Component.translatable(KEY_PREFIX + "common.restore_aspect_ratio"),
                (ctx, entry) -> restoreAspectRatio(logo.width(), logo.height(), 1, 1, this.editor.options().logo().texturePath()))
                .addIsActiveSupplier((contextMenu, contextMenuEntry) -> this.editor.options().logo().texturePath() != null);
        return menu;

    }

    ContextMenu createProgressBarContextMenu() {

        ContextMenu menu = new ContextMenu().setForceUIScale(true);
        Options.EarlyBarOptions bar = DrippyLoadingScreen.getOptions().earlyLoadingBar;

        addImageChooserEntry(menu, "progress_set_background", Component.translatable(KEY_PREFIX + "progress.set_background"), bar.backgroundTexturePath());
        addImageChooserEntry(menu, "progress_set_progress", Component.translatable(KEY_PREFIX + "progress.set_progress"), bar.progressTexturePath());

        menu.addSeparatorEntry("separator_after_image");

        addVanillaSizeEntry(menu, "progress_vanilla_size", bar.width(), bar.height(), () -> {
            EarlyLoadingLayout layout = this.editor.layout();
            return (layout != null) ? layout.bar() : null;
        });
        addSizeAndOffsetEntries(menu, "progress", KEY_PREFIX + "progress.size", KEY_PREFIX + "progress.offset", bar.width(), bar.height(), bar.offsetX(), bar.offsetY(), () -> isCustomSize(bar.width(), bar.height()));
        addResetPlacementEntry(menu, "progress_reset_placement", EarlyLoadingEditorScreen.SelectableElement.PROGRESS_BAR);

        menu.addSeparatorEntry("separator_after_offset");

        ContextMenu colorsMenu = new ContextMenu();
        menu.addSubMenuEntry("progress_colors", Component.translatable(KEY_PREFIX + "common.colors"), colorsMenu);
        addColorInputEntry(colorsMenu, "progress_frame_color", Component.translatable(KEY_PREFIX + "common.frame_color"), bar.frameColor(), false)
                .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(Component.translatable(KEY_PREFIX + "common.frame_color.desc")));
        addColorInputEntry(colorsMenu, "progress_fill_color", Component.translatable(KEY_PREFIX + "progress.fill_color"), bar.fillColor(), false)
                .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(Component.translatable(KEY_PREFIX + "progress.fill_color.desc")));
        addColorInputEntry(colorsMenu, "progress_text_color", Component.translatable(KEY_PREFIX + "common.text_color"), bar.textColor(), false);

        menu.addSeparatorEntry("separator_after_colors");

        menu.addValueCycleEntry("progress_show_text",
                        CommonCycles.cycleEnabledDisabled(KEY_PREFIX + "progress.show_text", bar.showText().getValue())
                                .addCycleListener(value -> this.editor.applyOptionChange(() -> bar.showText().setValue(value.getAsBoolean()))))
                .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(Component.translatable(KEY_PREFIX + "progress.show_text.desc")));
        addTextEntries(menu, "progress", KEY_PREFIX + "progress.text.desc", bar.text(), bar.textScale(), () -> this.editor.options().bar().showText());

        menu.addSeparatorEntry("separator_after_text");

        addHideEntry(menu, "progress_hide", bar.hidden());

        menu.addSeparatorEntry("progress_separator_before_restore_aspect");
        menu.addClickableEntry("progress_restore_aspect", Component.translatable(KEY_PREFIX + "common.restore_aspect_ratio"),
                (ctx, entry) -> restoreAspectRatio(bar.width(), bar.height(), EarlyLoadingOptions.MIN_BAR_WIDTH, EarlyLoadingOptions.MIN_BAR_HEIGHT, this.editor.options().bar().backgroundTexturePath(), this.editor.options().bar().progressTexturePath()))
                .addIsActiveSupplier((contextMenu, contextMenuEntry) -> this.editor.options().bar().backgroundTexturePath() != null || this.editor.options().bar().progressTexturePath() != null);
        return menu;

    }

    ContextMenu createLoggerContextMenu() {

        ContextMenu menu = new ContextMenu().setForceUIScale(true);
        Options.EarlyLoggerOptions logger = DrippyLoadingScreen.getOptions().earlyLoadingLogger;

        addColorInputEntry(menu, "logger_text_color", Component.translatable(KEY_PREFIX + "common.text_color"), logger.textColor(), false);
        addTextScaleEntry(menu, "logger_text_scale", logger.textScale());

        ContextMenu offsetMenu = new ContextMenu();
        menu.addSubMenuEntry("logger_offset", Component.translatable(KEY_PREFIX + "logger.offset"), offsetMenu);
        addIntegerInputEntry(offsetMenu, "logger_offset_x", Component.translatable(KEY_PREFIX + "common.offset_x"), logger.offsetX());
        addIntegerInputEntry(offsetMenu, "logger_offset_y", Component.translatable(KEY_PREFIX + "common.offset_y"), logger.offsetY());
        menu.addClickableEntry("logger_reset_position", Component.translatable(KEY_PREFIX + "common.reset_position"), (contextMenu, entry) -> this.editor.resetPlacement(EarlyLoadingEditorScreen.SelectableElement.LOGGER))
                .setIcon(MaterialIcons.UNDO);

        menu.addSeparatorEntry("logger_separator_before_hide");

        addHideEntry(menu, "logger_hide", logger.hidden());
        return menu;

    }

    ContextMenu createWatermarkContextMenu(EarlyLoadingEditorScreen.SelectableElement element, WatermarkCorner corner) {

        ContextMenu menu = new ContextMenu().setForceUIScale(true);
        Options.EarlyImageOptions watermark = DrippyLoadingScreen.getOptions().earlyLoadingWatermark(corner);
        String prefix = corner.optionKey();

        addImageChooserEntry(menu, prefix + "_set_image", Component.translatable(KEY_PREFIX + "watermark.set_image"), watermark.texturePath());

        menu.addSeparatorEntry("separator_after_image");

        addSizeAndOffsetEntries(menu, prefix, KEY_PREFIX + "watermark.size", KEY_PREFIX + "watermark.offset", watermark.width(), watermark.height(), watermark.offsetX(), watermark.offsetY(), null);
        addResetPlacementEntry(menu, prefix + "_reset_placement", element);

        menu.addSeparatorEntry(prefix + "_separator_before_restore_aspect");
        menu.addClickableEntry(prefix + "_restore_aspect", Component.translatable(KEY_PREFIX + "common.restore_aspect_ratio"),
                (ctx, entry) -> restoreAspectRatio(watermark.width(), watermark.height(), 1, 1, this.editor.options().watermark(corner).texturePath()))
                .addIsActiveSupplier((contextMenu, contextMenuEntry) -> this.editor.options().watermark(corner).texturePath() != null);

        return menu;

    }

    ContextMenu createUsageIndicatorContextMenu(EarlyLoadingEditorScreen.SelectableElement element, UsageIndicatorType type) {

        ContextMenu menu = new ContextMenu().setForceUIScale(true);
        Options.EarlyUsageIndicatorOptions indicator = DrippyLoadingScreen.getOptions().earlyLoadingUsageIndicator(type);
        String prefix = type.optionKey() + "_indicator";
        String keyBase = KEY_PREFIX + "usage_indicator";

        addImageChooserEntry(menu, prefix + "_set_background", Component.translatable(keyBase + ".set_background"), indicator.backgroundTexturePath());
        addImageChooserEntry(menu, prefix + "_set_fill", Component.translatable(keyBase + ".set_fill"), indicator.fillTexturePath());

        menu.addSeparatorEntry(prefix + "_separator_after_image");

        addSizeAndOffsetEntries(menu, prefix, keyBase + ".size", keyBase + ".offset", indicator.width(), indicator.height(), indicator.offsetX(), indicator.offsetY(), null);
        addResetPlacementEntry(menu, prefix + "_reset_placement", element);

        menu.addSeparatorEntry(prefix + "_separator_after_offset");

        ContextMenu colorsMenu = new ContextMenu();
        menu.addSubMenuEntry(prefix + "_colors", Component.translatable(KEY_PREFIX + "common.colors"), colorsMenu);
        addColorInputEntry(colorsMenu, prefix + "_frame_color", Component.translatable(KEY_PREFIX + "common.frame_color"), indicator.frameColor(), false)
                .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(Component.translatable(KEY_PREFIX + "common.frame_color.desc")));
        addColorInputEntry(colorsMenu, prefix + "_low_usage_color", Component.translatable(keyBase + ".low_usage_color"), indicator.lowUsageColor(), false)
                .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(Component.translatable(keyBase + ".low_usage_color.desc")));
        addColorInputEntry(colorsMenu, prefix + "_high_usage_color", Component.translatable(keyBase + ".high_usage_color"), indicator.highUsageColor(), false)
                .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(Component.translatable(keyBase + ".high_usage_color.desc")));
        addColorInputEntry(colorsMenu, prefix + "_text_color", Component.translatable(KEY_PREFIX + "common.text_color"), indicator.textColor(), false);

        menu.addSeparatorEntry(prefix + "_separator_after_colors");

        addTextEntries(menu, prefix, keyBase + ".text.desc." + type.optionKey(), indicator.text(), indicator.textScale(), null);

        menu.addSeparatorEntry(prefix + "_separator_after_text");

        addHideEntry(menu, prefix + "_hide", indicator.hidden());

        menu.addSeparatorEntry(prefix + "_separator_before_restore_aspect");
        menu.addClickableEntry(prefix + "_restore_aspect", Component.translatable(KEY_PREFIX + "common.restore_aspect_ratio"),
                (ctx, entry) -> restoreAspectRatio(indicator.width(), indicator.height(), EarlyLoadingOptions.MIN_INDICATOR_WIDTH, EarlyLoadingOptions.MIN_INDICATOR_HEIGHT,
                        this.editor.options().usageIndicator(type).backgroundTexturePath(), this.editor.options().usageIndicator(type).fillTexturePath()))
                .addIsActiveSupplier((contextMenu, contextMenuEntry) -> this.editor.options().usageIndicator(type).backgroundTexturePath() != null || this.editor.options().usageIndicator(type).fillTexturePath() != null);
        return menu;

    }

    /**
     * @param sizeActive Says if the size entries can get used, or {@code null} if they always can.
     */
    private void addSizeAndOffsetEntries(ContextMenu menu, String prefix, String sizeKey, String offsetKey, Options.Option<Integer> width, Options.Option<Integer> height, Options.Option<Integer> offsetX, Options.Option<Integer> offsetY, @Nullable BooleanSupplier sizeActive) {
        ContextMenu sizeMenu = new ContextMenu();
        var sizeEntry = menu.addSubMenuEntry(prefix + "_size", Component.translatable(sizeKey), sizeMenu);
        if (sizeActive != null) {
            sizeEntry.addIsActiveSupplier((contextMenu, entry) -> sizeActive.getAsBoolean());
        }
        addIntegerInputEntry(sizeMenu, prefix + "_width", Component.translatable(KEY_PREFIX + "common.width"), width);
        addIntegerInputEntry(sizeMenu, prefix + "_height", Component.translatable(KEY_PREFIX + "common.height"), height);
        ContextMenu offsetMenu = new ContextMenu();
        menu.addSubMenuEntry(prefix + "_offset", Component.translatable(offsetKey), offsetMenu);
        addIntegerInputEntry(offsetMenu, prefix + "_offset_x", Component.translatable(KEY_PREFIX + "common.offset_x"), offsetX);
        addIntegerInputEntry(offsetMenu, prefix + "_offset_y", Component.translatable(KEY_PREFIX + "common.offset_y"), offsetY);
    }

    /**
     * Adds the toggle between the size the element has in Minecraft's own loading screen and a custom size. Switching to a custom size keeps the
     * current size of the element.
     *
     * @param currentRect Where the element is in the preview right now.
     */
    private void addVanillaSizeEntry(ContextMenu menu, String entryIdentifier, Options.Option<Integer> width, Options.Option<Integer> height, Supplier<EarlyLoadingLayout.Rect> currentRect) {
        menu.addValueCycleEntry(entryIdentifier,
                        CommonCycles.cycleEnabledDisabled(KEY_PREFIX + "common.vanilla_size", !isCustomSize(width, height))
                                .addCycleListener(value -> this.editor.applyOptionChange(() -> {
                                    if (value.getAsBoolean()) {
                                        width.setValue(EarlyLoadingSettings.VANILLA_SIZE);
                                        height.setValue(EarlyLoadingSettings.VANILLA_SIZE);
                                        return;
                                    }
                                    EarlyLoadingLayout.Rect rect = currentRect.get();
                                    if (rect != null) {
                                        width.setValue(Math.max(1, Math.round(rect.width())));
                                        height.setValue(Math.max(1, Math.round(rect.height())));
                                    }
                                })))
                .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(Component.translatable(KEY_PREFIX + "common.vanilla_size.desc")));
    }

    private static boolean isCustomSize(Options.Option<Integer> width, Options.Option<Integer> height) {
        return width.getValue() > 0 || height.getValue() > 0;
    }

    private void addResetPlacementEntry(ContextMenu menu, String entryIdentifier, EarlyLoadingEditorScreen.SelectableElement element) {
        menu.addClickableEntry(entryIdentifier, Component.translatable(KEY_PREFIX + "common.reset_placement"), (contextMenu, entry) -> this.editor.resetPlacement(element))
                .setIcon(MaterialIcons.UNDO);
    }

    /**
     * Adds the entries for the text below a bar.
     *
     * @param textShown Says if the text is visible, so its entries can be inactive while it's not. {@code null} if the text is always visible.
     */
    private void addTextEntries(ContextMenu menu, String prefix, String textDescriptionKey, Options.Option<String> text, Options.Option<Float> textScale, @Nullable BooleanSupplier textShown) {
        var textEntry = addStringInputEntry(menu, prefix + "_text", Component.translatable(KEY_PREFIX + "common.text"), text)
                .setTooltipSupplier((contextMenu, entry) -> UITooltip.of(Component.translatable(textDescriptionKey)));
        var scaleEntry = addTextScaleEntry(menu, prefix + "_text_scale", textScale);
        if (textShown != null) {
            textEntry.addIsActiveSupplier((contextMenu, entry) -> textShown.getAsBoolean());
            scaleEntry.addIsActiveSupplier((contextMenu, entry) -> textShown.getAsBoolean());
        }
    }

    private ContextMenu.ClickableContextMenuEntry<?> addTextScaleEntry(ContextMenu menu, String entryIdentifier, Options.Option<Float> textScale) {
        return ContextMenuUtils.addRangeSliderInputContextMenuEntryTo(menu, entryIdentifier, Component.translatable(KEY_PREFIX + "common.text_scale"),
                        () -> (double) textScale.getValue(),
                        value -> this.editor.applyOptionChange(() -> textScale.setValue(snapTextScale(value))),
                        true, textScale.getDefaultValue(), EarlyLoadingOptions.MIN_TEXT_SCALE, EarlyLoadingOptions.MAX_TEXT_SCALE,
                        value -> Component.translatable(KEY_PREFIX + "common.text_scale.slider_label", String.format(Locale.ROOT, "%.2f", snapTextScale(value))))
                .setStackable(false);
    }

    private void addHideEntry(ContextMenu menu, String entryIdentifier, @Nullable Options.Option<Boolean> hidden) {
        if (hidden == null) {
            return;
        }
        menu.addValueCycleEntry(entryIdentifier,
                CommonCycles.cycleEnabledDisabled(KEY_PREFIX + "common.hide_element", hidden.getValue())
                        .addCycleListener(value -> this.editor.applyOptionChange(() -> hidden.setValue(value.getAsBoolean()))));
    }

    private static float snapTextScale(double value) {
        double snapped = Math.round(value / TEXT_SCALE_STEP) * TEXT_SCALE_STEP;
        return (float) MathUtils.clamp(snapped, EarlyLoadingOptions.MIN_TEXT_SCALE, EarlyLoadingOptions.MAX_TEXT_SCALE);
    }

    /**
     * Adds a color entry that works like FancyMenu's own color entries: clicking it opens the color picker, and its sub menu also allows
     * entering the color as HEX text and resetting it.
     *
     * @param automaticWhenEmpty If an empty value is valid and means the color gets chosen automatically.
     */
    private ContextMenu.SubMenuContextMenuEntry addColorInputEntry(ContextMenu menu, String entryIdentifier, Component label, Options.Option<String> option, boolean automaticWhenEmpty) {
        ContextMenu colorMenu = new ContextMenu();
        colorMenu.addClickableEntry("input_via_color_picker", Component.translatable("fancymenu.context_menu.entries.color.input_via_color_picker"), (contextMenu, entry) -> {
            contextMenu.closeMenuChain();
            openColorPicker(label, option);
        }).setIcon(MaterialIcons.DROPPER_EYE);
        colorMenu.addClickableEntry("input_as_string", Component.translatable("fancymenu.context_menu.entries.color.input_as_string"), (contextMenu, entry) -> {
            contextMenu.closeMenuChain();
            TextInputWindowBody input = new TextInputWindowBody(null, value -> {
                if (value != null) {
                    this.editor.applyOptionChange(() -> option.setValue(value.trim()));
                }
            });
            input.setTextValidator(body -> TextValidators.HEX_COLOR_TEXT_VALIDATOR.get(body.getText()));
            Dialogs.openGeneric(input, label, null, TextInputWindowBody.PIP_WINDOW_WIDTH, TextInputWindowBody.PIP_WINDOW_HEIGHT)
                    .getSecond().setIcon(MaterialIcons.TEXT_FIELDS);
            input.setText(option.getValue());
        }).setIcon(MaterialIcons.TEXT_FIELDS);
        colorMenu.addSeparatorEntry("separator_before_reset");
        colorMenu.addClickableEntry("reset_to_default", Component.translatable("fancymenu.common_components.reset"),
                        (contextMenu, entry) -> this.editor.applyOptionChange(() -> option.setValue(option.getDefaultValue())))
                .setIcon(MaterialIcons.UNDO);
        colorMenu.addSeparatorEntry("separator_before_current_value_display");
        colorMenu.addClickableEntry("current_value_display", Component.empty(), (contextMenu, entry) -> {})
                .setLabelSupplier((contextMenu, entry) -> buildCurrentColorLabel(option.getValue(), automaticWhenEmpty))
                .setClickSoundEnabled(false)
                .setChangeBackgroundColorOnHover(false)
                .setIcon(MaterialIcons.INFO);
        return menu.addEntry(ContextMenuUtils.createPrimaryActionSubMenuEntry(entryIdentifier, menu, label, colorMenu, "input_via_color_picker")
                .setIcon(MaterialIcons.PALETTE));
    }

    /**
     * Shows the current HEX value next to a swatch of the color itself.
     */
    private static Component buildCurrentColorLabel(@Nullable String hex, boolean automaticWhenEmpty) {
        Integer color = EarlyLoadingColors.parseOrNull(hex);
        Component value;
        if (color != null) {
            value = Component.literal("■ ").setStyle(Style.EMPTY.withColor(color & 0xFFFFFF))
                    .append(Component.literal(hex).setStyle(Style.EMPTY.withColor(UIBase.getUITheme().success_color.getColorInt())));
        } else if (automaticWhenEmpty) {
            value = Component.translatable(KEY_PREFIX + "common.color.automatic").setStyle(Style.EMPTY.withColor(UIBase.getUITheme().success_color.getColorInt()));
        } else {
            value = Component.literal("---").setStyle(Style.EMPTY.withColor(UIBase.getUITheme().error_color.getColorInt()));
        }
        return Component.translatable("fancymenu.context_menu.entries.choose_or_set.current", value);
    }

    /**
     * Opens FancyMenu's color picker. The picked color is only previewed while picking and gets saved once when the picker is done,
     * because every saved option change rewrites the whole options file.
     */
    private void openColorPicker(Component title, Options.Option<String> option) {
        String original = option.getValue();
        DrawableColor preset = (EarlyLoadingColors.parseOrNull(original) != null) ? DrawableColor.of(original) : null;
        ColorPickerWindowBody picker = new ColorPickerWindowBody(preset,
                color -> {
                    if (color != null) {
                        this.editor.previewColor(new ColorPreview(option.getKey(), color.getHex()));
                    }
                },
                color -> {
                    this.editor.previewColor(null);
                    if (color != null) {
                        this.editor.applyOptionChange(() -> option.setValue(color.getHex()));
                    }
                },
                color -> this.editor.previewColor(null));
        PiPWindow window = new PiPWindow(title)
                .setScreen(picker)
                .setForceFancyMenuUiScale(true)
                .setMinSize(ColorPickerWindowBody.PIP_WINDOW_WIDTH, ColorPickerWindowBody.PIP_WINDOW_HEIGHT)
                .setSize(ColorPickerWindowBody.PIP_WINDOW_WIDTH, ColorPickerWindowBody.PIP_WINDOW_HEIGHT);
        PiPWindowHandler.INSTANCE.openWindowCentered(window, null);
    }

    private void addIntegerInputEntry(ContextMenu menu, String entryIdentifier, Component label, Options.Option<Integer> option) {
        ContextMenuUtils.addIntegerInputContextMenuEntryTo(menu, entryIdentifier, label,
                        option::getValue,
                        value -> this.editor.applyOptionChange(() -> option.setValue(value != null ? value : option.getDefaultValue())),
                        true, option.getDefaultValue(), null, null)
                .setStackable(false);
    }

    private ContextMenu.ClickableContextMenuEntry<?> addStringInputEntry(ContextMenu menu, String entryIdentifier, Component label, Options.Option<String> option) {
        return ContextMenuUtils.addInputContextMenuEntryTo(menu, entryIdentifier, label,
                        option::getValue,
                        value -> this.editor.applyOptionChange(() -> option.setValue((value != null) ? value : option.getDefaultValue())),
                        true, option.getDefaultValue(), null, false, false, null, null)
                .setStackable(false);
    }

    private void addImageChooserEntry(ContextMenu menu, String entryIdentifier, Component label, Options.Option<String> option) {
        ResourceSupplier<ITexture> defaultSupplier = createRawImageSupplier(option.getDefaultValue());
        ContextMenuUtils.addGenericResourceChooserContextMenuEntryTo(menu, entryIdentifier,
                        () -> ResourceChooserWindowBody.image(PNG_APNG_FILE_FILTER, s -> {}),
                        ResourceSupplier::image,
                        defaultSupplier,
                        () -> createRawImageSupplier(option.getValue()),
                        supplier -> this.editor.applyOptionChange(() -> option.setValue(normalizeResourceSource(supplier.getSourceWithoutPrefix()))),
                        label,
                        true,
                        PNG_APNG_FILE_TYPES,
                        PNG_APNG_FILE_FILTER,
                        false,
                        true,
                        true)
                .setStackable(false);
    }

    /**
     * Gives the element the aspect ratio of its first image that is available.
     */
    private void restoreAspectRatio(Options.Option<Integer> widthOption, Options.Option<Integer> heightOption, int minWidth, int minHeight, @Nullable String... texturePaths) {
        for (String path : texturePaths) {
            EditorTexture texture = this.editor.fetchTexture(path);
            if (texture == null) {
                continue;
            }
            AspectSize target = calculateAspectSize(widthOption.getValue(), heightOption.getValue(), texture.width(), texture.height(), minWidth, minHeight);
            if (target != null) {
                this.editor.applyOptionChange(() -> {
                    widthOption.setValue(target.width());
                    heightOption.setValue(target.height());
                });
            }
            return;
        }
        LOGGER.warn("[DRIPPY LOADING SCREEN] Can't restore the aspect ratio of the early loading element, because its image isn't available.");
    }

    /**
     * Picks the size closest to the configured size that has the aspect ratio of the texture.
     */
    @Nullable
    private static AspectSize calculateAspectSize(int configuredWidth, int configuredHeight, int textureWidth, int textureHeight, int minWidth, int minHeight) {
        if (textureWidth <= 0 || textureHeight <= 0) {
            return null;
        }
        float aspect = textureWidth / (float) textureHeight;
        if (!Float.isFinite(aspect) || aspect <= 0.0f) {
            return null;
        }
        int resolvedWidth = configuredWidth > 0 ? configuredWidth : textureWidth;
        int resolvedHeight = configuredHeight > 0 ? configuredHeight : textureHeight;
        if (configuredWidth <= 0 && configuredHeight <= 0) {
            return adjustWidthToAspect(aspect, minWidth, minHeight, resolvedHeight);
        }
        resolvedWidth = Math.max(minWidth, resolvedWidth);
        resolvedHeight = Math.max(minHeight, resolvedHeight);
        AspectSize widthLocked = adjustWidthToAspect(aspect, minWidth, minHeight, resolvedHeight);
        AspectSize heightLocked = adjustHeightToAspect(aspect, minWidth, minHeight, resolvedWidth);
        if (configuredWidth <= 0) {
            return widthLocked;
        }
        if (configuredHeight <= 0) {
            return heightLocked;
        }
        long widthCost = Math.abs((long) widthLocked.width() - resolvedWidth) + Math.abs((long) widthLocked.height() - resolvedHeight);
        long heightCost = Math.abs((long) heightLocked.width() - resolvedWidth) + Math.abs((long) heightLocked.height() - resolvedHeight);
        return (widthCost <= heightCost) ? widthLocked : heightLocked;
    }

    private static AspectSize adjustWidthToAspect(float aspect, int minWidth, int minHeight, int baseHeight) {
        int height = Math.max(minHeight, baseHeight);
        int width = Math.max(minWidth, Math.max(1, Math.round(height * aspect)));
        int recomputedHeight = Math.max(minHeight, Math.max(1, Math.round(width / aspect)));
        if (recomputedHeight != height) {
            height = recomputedHeight;
            width = Math.max(minWidth, Math.max(1, Math.round(height * aspect)));
        }
        return new AspectSize(width, height);
    }

    private static AspectSize adjustHeightToAspect(float aspect, int minWidth, int minHeight, int baseWidth) {
        int width = Math.max(minWidth, baseWidth);
        int height = Math.max(minHeight, Math.max(1, Math.round(width / aspect)));
        int recomputedWidth = Math.max(minWidth, Math.max(1, Math.round(height * aspect)));
        if (recomputedWidth != width) {
            width = recomputedWidth;
            height = Math.max(minHeight, Math.max(1, Math.round(width / aspect)));
        }
        return new AspectSize(width, height);
    }

    private static String normalizeResourceSource(@Nullable String source) {
        return (source == null) ? "" : source.trim();
    }

    static ResourceSupplier<ITexture> createRawImageSupplier(@Nullable String source) {
        if (source == null || source.isBlank()) {
            return ResourceSupplier.empty(ITexture.class, FileMediaType.IMAGE);
        }
        try {
            return ResourceSupplier.image(source);
        } catch (Exception ex) {
            LOGGER.warn("[DRIPPY LOADING SCREEN] Failed to build image supplier for {}", source, ex);
            return ResourceSupplier.empty(ITexture.class, FileMediaType.IMAGE);
        }
    }

    private record AspectSize(int width, int height) {}

    /**
     * An unsaved color of a color option, shown while the user is still picking it, so the options file doesn't get rewritten for every
     * small change of the color picker.
     */
    record ColorPreview(@NotNull String key, @NotNull String hex) {}

}
