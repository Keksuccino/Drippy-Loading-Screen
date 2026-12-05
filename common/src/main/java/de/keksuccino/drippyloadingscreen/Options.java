package de.keksuccino.drippyloadingscreen;

import de.keksuccino.fancymenu.util.AbstractOptions;
import de.keksuccino.konkrete.config.Config;

public class Options extends AbstractOptions {

    protected final Config config = new Config(DrippyLoadingScreen.MOD_DIR.getAbsolutePath().replace("\\", "/") + "/options.txt");

    public final Option<Boolean> allowUniversalLayouts = new Option<>(config, "allow_universal_layouts", false, "general");
    public final Option<Boolean> earlyFadeOutElements = new Option<>(config, "early_fade_out_elements", true, "general");
    public final Option<Boolean> waitForTexturesInLoading = new Option<>(config, "wait_for_textures_in_loading", true, "general");
    public final Option<Boolean> fadeInOutLoadingScreen = new Option<>(config, "fade_out_loading_screen", true, "general");

    public final Option<String> earlyLoadingBackgroundTexturePath = new Option<>(config, "early_loading_background_texture_path", "/config/fancymenu/assets/some_image.png", "early_loading"); // supports PNG and APNG; falls back to Vanilla-like color background if image not found (respects Minecraft's dark background setting like NeoForge)
    public final Option<Boolean> earlyLoadingBackgroundPreserveAspectRatio = new Option<>(config, "early_loading_background_preserve_aspect_ratio", true, "early_loading");
    public final Option<String> earlyLoadingLogoTexturePath = new Option<>(config, "early_loading_logo_texture_path", "/config/fancymenu/assets/some_image.png", "early_loading"); // supports PNG and APNG; falls back to Vanilla Mojang logo if image not found
    public final Option<Integer> earlyLoadingLogoWidth = new Option<>(config, "early_loading_logo_width", 480, "early_loading");
    public final Option<Integer> earlyLoadingLogoHeight = new Option<>(config, "early_loading_logo_height", 120, "early_loading");
    public final Option<Integer> earlyLoadingLogoPositionOffsetX = new Option<>(config, "early_loading_logo_position_offset_x", 0, "early_loading"); // logo is rendered perfectly centered on the X axis by default
    public final Option<Integer> earlyLoadingLogoPositionOffsetY = new Option<>(config, "early_loading_logo_position_offset_y", -50, "early_loading"); // logo is rendered pretty much centered on the Y axis by default, slightly higher than absolute center
    public final Option<String> earlyLoadingWindowTitle = new Option<>(config, "early_loading_window_title", "Minecraft", "early_loading"); // falls back to "Minecraft" if empty/blank value is set
    public final Option<String> earlyLoadingBarBackgroundTexturePath = new Option<>(config, "early_loading_bar_background_texture_path", "/config/fancymenu/assets/some_bar_background_image.png", "early_loading"); // supports PNG and APNG; bar falls back to Vanilla-like dynamically rendered background if image not found
    public final Option<String> earlyLoadingBarProgressTexturePath = new Option<>(config, "early_loading_bar_progress_texture_path", "/config/fancymenu/assets/some_bar_progress_image.png", "early_loading"); // supports PNG and APNG; bar falls back to Vanilla-like dynamically rendered progress if image not found
    public final Option<Integer> earlyLoadingBarWidth = new Option<>(config, "early_loading_bar_width", 400, "early_loading");
    public final Option<Integer> earlyLoadingBarHeight = new Option<>(config, "early_loading_bar_height", 40, "early_loading");
    public final Option<Integer> earlyLoadingBarPositionOffsetX = new Option<>(config, "early_loading_bar_position_offset_x", 0, "early_loading"); // progress bar is rendered below logo by default
    public final Option<Integer> earlyLoadingBarPositionOffsetY = new Option<>(config, "early_loading_bar_position_offset_y", 50, "early_loading"); // progress bar is rendered below logo by default
    public final Option<Integer> earlyLoadingWindowWidth = new Option<>(config, "early_loading_window_width", -1, "early_loading"); // uses NeoForge's own width setting if -1, otherwise uses this one instead
    public final Option<Integer> earlyLoadingWindowHeight = new Option<>(config, "early_loading_window_height", -1, "early_loading"); // uses NeoForge's own height setting if -1, otherwise uses this one instead
    public final Option<Boolean> earlyLoadingHideLogo = new Option<>(config, "early_loading_hide_logo", false, "early_loading"); // if true, the logo in the early loading screen will be hidden
    public final Option<Boolean> earlyLoadingHideBar = new Option<>(config, "early_loading_hide_bar", false, "early_loading"); // if true, the progress bar in the early loading screen will be hidden
    public final Option<String> earlyLoadingTopLeftWatermarkTexturePath = new Option<>(config, "early_loading_top_left_watermark_texture_path", "/config/fancymenu/assets/some_image.png", "early_loading"); // supports PNG and APNG; watermark does not render (is invisible) when the input texture is invalid or doesn't exist
    public final Option<Integer> earlyLoadingTopLeftWatermarkTextureWidth = new Option<>(config, "early_loading_top_left_watermark_width", 100, "early_loading");
    public final Option<Integer> earlyLoadingTopLeftWatermarkTextureHeight = new Option<>(config, "early_loading_top_left_watermark_height", 100, "early_loading");
    public final Option<Integer> earlyLoadingTopLeftWatermarkTexturePositionOffsetX = new Option<>(config, "early_loading_top_left_watermark_position_offset_x", 0, "early_loading");
    public final Option<Integer> earlyLoadingTopLeftWatermarkTexturePositionOffsetY = new Option<>(config, "early_loading_top_left_watermark_position_offset_y", 0, "early_loading");
    public final Option<String> earlyLoadingTopRightWatermarkTexturePath = new Option<>(config, "early_loading_top_right_watermark_texture_path", "/config/fancymenu/assets/some_image.png", "early_loading"); // supports PNG and APNG; watermark does not render (is invisible) when the input texture is invalid or doesn't exist
    public final Option<Integer> earlyLoadingTopRightWatermarkTextureWidth = new Option<>(config, "early_loading_top_right_watermark_width", 100, "early_loading");
    public final Option<Integer> earlyLoadingTopRightWatermarkTextureHeight = new Option<>(config, "early_loading_top_right_watermark_height", 100, "early_loading");
    public final Option<Integer> earlyLoadingTopRightWatermarkTexturePositionOffsetX = new Option<>(config, "early_loading_top_right_watermark_position_offset_x", 0, "early_loading");
    public final Option<Integer> earlyLoadingTopRightWatermarkTexturePositionOffsetY = new Option<>(config, "early_loading_top_right_watermark_position_offset_y", 0, "early_loading");
    public final Option<String> earlyLoadingBottomLeftWatermarkTexturePath = new Option<>(config, "early_loading_bottom_left_watermark_texture_path", "/config/fancymenu/assets/some_image.png", "early_loading"); // supports PNG and APNG; watermark does not render (is invisible) when the input texture is invalid or doesn't exist
    public final Option<Integer> earlyLoadingBottomLeftWatermarkTextureWidth = new Option<>(config, "early_loading_bottom_left_watermark_width", 100, "early_loading");
    public final Option<Integer> earlyLoadingBottomLeftWatermarkTextureHeight = new Option<>(config, "early_loading_bottom_left_watermark_height", 100, "early_loading");
    public final Option<Integer> earlyLoadingBottomLeftWatermarkTexturePositionOffsetX = new Option<>(config, "early_loading_bottom_left_watermark_position_offset_x", 0, "early_loading");
    public final Option<Integer> earlyLoadingBottomLeftWatermarkTexturePositionOffsetY = new Option<>(config, "early_loading_bottom_left_watermark_position_offset_y", 0, "early_loading");
    public final Option<String> earlyLoadingBottomRightWatermarkTexturePath = new Option<>(config, "early_loading_bottom_right_watermark_texture_path", "/config/fancymenu/assets/some_image.png", "early_loading"); // supports PNG and APNG; watermark does not render (is invisible) when the input texture is invalid or doesn't exist
    public final Option<Integer> earlyLoadingBottomRightWatermarkTextureWidth = new Option<>(config, "early_loading_bottom_right_watermark_width", 100, "early_loading");
    public final Option<Integer> earlyLoadingBottomRightWatermarkTextureHeight = new Option<>(config, "early_loading_bottom_right_watermark_height", 100, "early_loading");
    public final Option<Integer> earlyLoadingBottomRightWatermarkTexturePositionOffsetX = new Option<>(config, "early_loading_bottom_right_watermark_position_offset_x", 0, "early_loading");
    public final Option<Integer> earlyLoadingBottomRightWatermarkTexturePositionOffsetY = new Option<>(config, "early_loading_bottom_right_watermark_position_offset_y", 0, "early_loading");
    public final Option<Boolean> earlyLoadingHideLogger = new Option<>(config, "early_loading_hide_logger", false, "early_loading");
    // CPU and memory usage indicators; their defaults need to match UsageIndicatorOptions#defaults of the earlywindow module
    public final Option<Boolean> earlyLoadingHideCpuIndicator = new Option<>(config, "early_loading_hide_cpu_indicator", true, "early_loading");
    public final Option<Integer> earlyLoadingCpuIndicatorWidth = new Option<>(config, "early_loading_cpu_indicator_width", 200, "early_loading");
    public final Option<Integer> earlyLoadingCpuIndicatorHeight = new Option<>(config, "early_loading_cpu_indicator_height", 12, "early_loading");
    public final Option<Integer> earlyLoadingCpuIndicatorPositionOffsetX = new Option<>(config, "early_loading_cpu_indicator_position_offset_x", 110, "early_loading"); // indicator is anchored at the top center of the window
    public final Option<Integer> earlyLoadingCpuIndicatorPositionOffsetY = new Option<>(config, "early_loading_cpu_indicator_position_offset_y", 24, "early_loading");
    public final Option<String> earlyLoadingCpuIndicatorBackgroundTexturePath = new Option<>(config, "early_loading_cpu_indicator_background_texture_path", "/config/fancymenu/assets/some_bar_background_image.png", "early_loading"); // supports PNG and APNG; bar falls back to a Vanilla-like frame if image not found
    public final Option<String> earlyLoadingCpuIndicatorFillTexturePath = new Option<>(config, "early_loading_cpu_indicator_fill_texture_path", "/config/fancymenu/assets/some_bar_progress_image.png", "early_loading"); // supports PNG and APNG; fill falls back to the usage colors if image not found
    public final Option<String> earlyLoadingCpuIndicatorFrameColor = new Option<>(config, "early_loading_cpu_indicator_frame_color", "#FFFFFF", "early_loading");
    public final Option<String> earlyLoadingCpuIndicatorLowUsageColor = new Option<>(config, "early_loading_cpu_indicator_low_usage_color", "#007F00", "early_loading");
    public final Option<String> earlyLoadingCpuIndicatorHighUsageColor = new Option<>(config, "early_loading_cpu_indicator_high_usage_color", "#FF7F00", "early_loading");
    public final Option<String> earlyLoadingCpuIndicatorTextColor = new Option<>(config, "early_loading_cpu_indicator_text_color", "#FFFFFF", "early_loading");
    public final Option<String> earlyLoadingCpuIndicatorText = new Option<>(config, "early_loading_cpu_indicator_text", "CPU: {usage}%", "early_loading"); // supports {usage}; no text gets rendered if empty
    public final Option<Float> earlyLoadingCpuIndicatorTextScale = new Option<>(config, "early_loading_cpu_indicator_text_scale", 1.0F, "early_loading");
    public final Option<Boolean> earlyLoadingHideMemoryIndicator = new Option<>(config, "early_loading_hide_memory_indicator", true, "early_loading");
    public final Option<Integer> earlyLoadingMemoryIndicatorWidth = new Option<>(config, "early_loading_memory_indicator_width", 200, "early_loading");
    public final Option<Integer> earlyLoadingMemoryIndicatorHeight = new Option<>(config, "early_loading_memory_indicator_height", 12, "early_loading");
    public final Option<Integer> earlyLoadingMemoryIndicatorPositionOffsetX = new Option<>(config, "early_loading_memory_indicator_position_offset_x", -110, "early_loading"); // indicator is anchored at the top center of the window
    public final Option<Integer> earlyLoadingMemoryIndicatorPositionOffsetY = new Option<>(config, "early_loading_memory_indicator_position_offset_y", 24, "early_loading");
    public final Option<String> earlyLoadingMemoryIndicatorBackgroundTexturePath = new Option<>(config, "early_loading_memory_indicator_background_texture_path", "/config/fancymenu/assets/some_bar_background_image.png", "early_loading"); // supports PNG and APNG; bar falls back to a Vanilla-like frame if image not found
    public final Option<String> earlyLoadingMemoryIndicatorFillTexturePath = new Option<>(config, "early_loading_memory_indicator_fill_texture_path", "/config/fancymenu/assets/some_bar_progress_image.png", "early_loading"); // supports PNG and APNG; fill falls back to the usage colors if image not found
    public final Option<String> earlyLoadingMemoryIndicatorFrameColor = new Option<>(config, "early_loading_memory_indicator_frame_color", "#FFFFFF", "early_loading");
    public final Option<String> earlyLoadingMemoryIndicatorLowUsageColor = new Option<>(config, "early_loading_memory_indicator_low_usage_color", "#007F00", "early_loading");
    public final Option<String> earlyLoadingMemoryIndicatorHighUsageColor = new Option<>(config, "early_loading_memory_indicator_high_usage_color", "#FF7F00", "early_loading");
    public final Option<String> earlyLoadingMemoryIndicatorTextColor = new Option<>(config, "early_loading_memory_indicator_text_color", "#FFFFFF", "early_loading");
    public final Option<String> earlyLoadingMemoryIndicatorText = new Option<>(config, "early_loading_memory_indicator_text", "Memory: {used}/{max} MB ({usage}%)", "early_loading"); // supports {usage}, {used} and {max}; no text gets rendered if empty
    public final Option<Float> earlyLoadingMemoryIndicatorTextScale = new Option<>(config, "early_loading_memory_indicator_text_scale", 1.0F, "early_loading");

    public Options() {
        this.config.syncConfig();
        this.config.clearUnusedValues();
    }

}
