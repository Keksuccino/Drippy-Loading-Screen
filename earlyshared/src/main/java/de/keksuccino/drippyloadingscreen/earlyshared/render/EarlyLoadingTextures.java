package de.keksuccino.drippyloadingscreen.earlyshared.render;

import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlyshared.options.WatermarkCorner;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.EnumMap;

/**
 * The textures of the early window elements. {@code null} means the element has no image.
 *
 * @param <T> The texture type of the canvas the textures belong to.
 */
public final class EarlyLoadingTextures<T extends EarlyLoadingCanvas.Texture> {

    @Nullable
    private T background;
    @Nullable
    private T logo;
    private boolean bundledMojangLogo;
    @Nullable
    private T barBackground;
    @Nullable
    private T barProgress;
    private final EnumMap<WatermarkCorner, T> watermarks = new EnumMap<>(WatermarkCorner.class);
    private final EnumMap<UsageIndicatorType, T> usageIndicatorBackgrounds = new EnumMap<>(UsageIndicatorType.class);
    private final EnumMap<UsageIndicatorType, T> usageIndicatorFills = new EnumMap<>(UsageIndicatorType.class);

    @Nullable
    public T background() {
        return this.background;
    }

    public void setBackground(@Nullable T background) {
        this.background = background;
    }

    @Nullable
    public T logo() {
        return this.logo;
    }

    /**
     * @param bundledMojangLogo If the logo is Minecraft's Mojang Studios logo, which has both of its halves stacked in its texture.
     */
    public void setLogo(@Nullable T logo, boolean bundledMojangLogo) {
        this.logo = logo;
        this.bundledMojangLogo = (logo != null) && bundledMojangLogo;
    }

    public boolean isBundledMojangLogo() {
        return this.bundledMojangLogo;
    }

    @Nullable
    public T barBackground() {
        return this.barBackground;
    }

    public void setBarBackground(@Nullable T barBackground) {
        this.barBackground = barBackground;
    }

    @Nullable
    public T barProgress() {
        return this.barProgress;
    }

    public void setBarProgress(@Nullable T barProgress) {
        this.barProgress = barProgress;
    }

    @Nullable
    public T watermark(@NotNull WatermarkCorner corner) {
        return this.watermarks.get(corner);
    }

    public void setWatermark(@NotNull WatermarkCorner corner, @Nullable T texture) {
        this.watermarks.put(corner, texture);
    }

    @Nullable
    public T usageIndicatorBackground(@NotNull UsageIndicatorType type) {
        return this.usageIndicatorBackgrounds.get(type);
    }

    public void setUsageIndicatorBackground(@NotNull UsageIndicatorType type, @Nullable T texture) {
        this.usageIndicatorBackgrounds.put(type, texture);
    }

    @Nullable
    public T usageIndicatorFill(@NotNull UsageIndicatorType type) {
        return this.usageIndicatorFills.get(type);
    }

    public void setUsageIndicatorFill(@NotNull UsageIndicatorType type, @Nullable T texture) {
        this.usageIndicatorFills.put(type, texture);
    }

}
