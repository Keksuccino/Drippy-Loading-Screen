package de.keksuccino.drippyloadingscreen.earlyshared.render;

import de.keksuccino.drippyloadingscreen.earlyshared.indicator.SystemUsageSampler;
import de.keksuccino.drippyloadingscreen.earlyshared.indicator.SystemUsageSampler.UsageSnapshot;
import de.keksuccino.drippyloadingscreen.earlyshared.indicator.UsageIndicatorType;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions.BarOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.EarlyLoadingOptions.UsageIndicatorOptions;
import de.keksuccino.drippyloadingscreen.earlyshared.options.WatermarkCorner;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Rect;
import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingLayout.Viewport;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingColors;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingMath;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingText;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/**
 * Renders the early loading screen: background, logo, progress bar, watermarks, usage indicators and the logger overlay, in that order.<br>
 * The early window and the editor preview both render with this, each on its own {@link EarlyLoadingCanvas}. One renderer instance keeps
 * the animated state of one window, so every window needs its own instance. Needs to get closed when it's not needed anymore.
 *
 * @param <T> The texture type of the canvas.
 */
public final class EarlyLoadingRenderer<T extends EarlyLoadingCanvas.Texture> implements AutoCloseable {

    private static final float INDETERMINATE_SEGMENT_WIDTH = 0.3f;
    private static final float USAGE_FOLLOW_SPEED = 6.0f;
    private static final float MIN_LOGGER_LINE_OPACITY = 0.01f;
    /** Overlap of both halves of the Mojang Studios logo, the same as in Minecraft's loading screen. */
    private static final float MOJANG_LOGO_U_OVERLAP = 0.0625f;
    /** The memory indicator gets rendered first, so the CPU indicator is on top when both overlap. */
    private static final UsageIndicatorType[] USAGE_INDICATOR_ORDER = {UsageIndicatorType.MEMORY, UsageIndicatorType.CPU};

    private final EnumMap<UsageIndicatorType, UsageIndicatorState> usageIndicatorStates = new EnumMap<>(UsageIndicatorType.class);
    private final List<LoggerLine> loggerLines = new ArrayList<>(EarlyLoadingLayout.LOGGER_MAX_VISIBLE_LINES);
    @Nullable
    private SystemUsageSampler usageSampler;
    @Nullable
    private String barTextTemplate;
    private int barTextPercent = -1;
    private String barText = "";
    private long lastFrameNanos;

    public EarlyLoadingRenderer() {
        for (UsageIndicatorType type : UsageIndicatorType.values()) {
            this.usageIndicatorStates.put(type, new UsageIndicatorState());
        }
    }

    /**
     * Renders a frame and returns the layout it used, including where the texts ended up.
     */
    @NotNull
    public EarlyLoadingLayout render(@NotNull EarlyLoadingCanvas<T> canvas, @NotNull Frame<T> frame) {
        return render(canvas, frame, null);
    }

    /**
     * Renders a frame and returns the layout it used, including where the texts ended up.
     *
     * @param afterBackground Gets called after the background got rendered, to draw something between the background and the elements.
     */
    @NotNull
    public EarlyLoadingLayout render(@NotNull EarlyLoadingCanvas<T> canvas, @NotNull Frame<T> frame, @Nullable Runnable afterBackground) {
        float deltaSeconds = (this.lastFrameNanos == 0L) ? 0.0f : Math.max(0.0f, (frame.frameNanos() - this.lastFrameNanos) / 1_000_000_000f);
        this.lastFrameNanos = frame.frameNanos();
        EarlyLoadingLayout layout = new EarlyLoadingLayout(frame.options(), frame.viewport(), frame.textures());
        renderBackground(canvas, frame, layout);
        if (afterBackground != null) {
            afterBackground.run();
        }
        renderLogo(canvas, frame, layout);
        renderBar(canvas, frame, layout);
        renderWatermarks(canvas, frame, layout);
        renderUsageIndicators(canvas, frame, layout, deltaSeconds);
        renderLogger(canvas, frame, layout);
        return layout;
    }

    private void renderBackground(EarlyLoadingCanvas<T> canvas, Frame<T> frame, EarlyLoadingLayout layout) {
        canvas.fill(0.0f, 0.0f, layout.width(), layout.height(), frame.backgroundColor() | 0xFF000000);
        T texture = frame.textures().background();
        Rect rect = layout.background();
        if (texture != null && rect != null) {
            canvas.texture(texture, rect.x(), rect.y(), rect.width(), rect.height(), 0.0f, 0.0f, 1.0f, 1.0f);
        }
    }

    private void renderLogo(EarlyLoadingCanvas<T> canvas, Frame<T> frame, EarlyLoadingLayout layout) {
        T texture = frame.textures().logo();
        if (texture == null || (frame.options().logo().hidden() && !frame.preview())) {
            return;
        }
        Rect rect = layout.logo();
        if (!frame.textures().isBundledMojangLogo()) {
            canvas.texture(texture, rect.x(), rect.y(), rect.width(), rect.height(), 0.0f, 0.0f, 1.0f, 1.0f);
            return;
        }
        // Minecraft's logo texture has the left half of the logo stacked on top of the right half
        float leftWidth = rect.width() * 0.5f;
        float margin = MOJANG_LOGO_U_OVERLAP / Math.max(1.0f, texture.width());
        canvas.texture(texture, rect.x(), rect.y(), leftWidth, rect.height(), -margin, 0.0f, 1.0f - margin, 0.5f);
        canvas.texture(texture, rect.x() + leftWidth, rect.y(), rect.width() - leftWidth, rect.height(), margin, 0.5f, 1.0f + margin, 1.0f);
    }

    private void renderBar(EarlyLoadingCanvas<T> canvas, Frame<T> frame, EarlyLoadingLayout layout) {
        BarOptions options = frame.options().bar();
        if (options.hidden() && !frame.preview()) {
            return;
        }
        Rect rect = layout.bar();
        T backgroundTexture = frame.textures().barBackground();
        T progressTexture = frame.textures().barProgress();
        // Without any bar image, the bar looks like the one of Minecraft's loading screen
        boolean vanillaBar = (backgroundTexture == null) && (progressTexture == null);
        FrameMetrics metrics = FrameMetrics.of(rect, layout.pixelScale());
        if (backgroundTexture != null) {
            canvas.texture(backgroundTexture, rect.x(), rect.y(), rect.width(), rect.height(), 0.0f, 0.0f, 1.0f, 1.0f);
        } else {
            if (!vanillaBar) {
                canvas.fill(rect.x(), rect.y(), rect.width(), rect.height(), EarlyLoadingColors.multiplyAlpha(EarlyLoadingColors.scaleBrightness(frame.backgroundColor() | 0xFF000000, 0.5f), 0.9f));
            }
            drawFrame(canvas, rect, metrics.border(), options.frameColor());
        }

        EarlyLoadingProgress progress = frame.progress();
        if (progress.isIndeterminate()) {
            float start = progress.indeterminateOffset();
            float end = start + INDETERMINATE_SEGMENT_WIDTH;
            drawBarSegment(canvas, rect, start, Math.min(1.0f, end), progressTexture, vanillaBar, metrics, options.fillColor());
            if (end > 1.0f) {
                drawBarSegment(canvas, rect, 0.0f, end - 1.0f, progressTexture, vanillaBar, metrics, options.fillColor());
            }
        } else {
            drawBarSegment(canvas, rect, 0.0f, progress.displayedProgress(), progressTexture, vanillaBar, metrics, options.fillColor());
        }

        if (options.showText()) {
            int percent = Math.round(progress.displayedProgress() * 100.0f);
            // The text only changes with the percent, so it doesn't get rebuilt every frame
            if (percent != this.barTextPercent || !options.text().equals(this.barTextTemplate)) {
                this.barTextPercent = percent;
                this.barTextTemplate = options.text();
                this.barText = EarlyLoadingText.sanitize(EarlyLoadingText.formatProgressText(options.text(), progress.displayedProgress()));
            }
            layout.barText = drawTextBelow(canvas, layout, rect, this.barText, options.textScale(), options.textColor());
        }
    }

    private void drawBarSegment(EarlyLoadingCanvas<T> canvas, Rect rect, float start, float end, @Nullable T progressTexture, boolean vanillaBar, FrameMetrics metrics, int fillColor) {
        if (end <= start) {
            return;
        }
        if (progressTexture != null) {
            canvas.texture(progressTexture, rect.x() + rect.width() * start, rect.y(), rect.width() * (end - start), rect.height(), start, 0.0f, end, 1.0f);
        } else if (vanillaBar) {
            // The fill of the Vanilla-like bar sits inside its frame
            float innerWidth = Math.max(0.0f, rect.width() - metrics.horizontalInset() * 2.0f);
            float innerHeight = Math.max(0.0f, rect.height() - metrics.verticalInset() * 2.0f);
            float segmentWidth = innerWidth * (end - start);
            if (segmentWidth > 0.0f && innerHeight > 0.0f) {
                canvas.fill(rect.x() + metrics.horizontalInset() + innerWidth * start, rect.y() + metrics.verticalInset(), segmentWidth, innerHeight, fillColor);
            }
        } else {
            canvas.fill(rect.x() + rect.width() * start, rect.y(), rect.width() * (end - start), rect.height(), fillColor);
        }
    }

    private void renderWatermarks(EarlyLoadingCanvas<T> canvas, Frame<T> frame, EarlyLoadingLayout layout) {
        for (WatermarkCorner corner : WatermarkCorner.values()) {
            T texture = frame.textures().watermark(corner);
            if (texture != null) {
                Rect rect = layout.watermark(corner);
                canvas.texture(texture, rect.x(), rect.y(), rect.width(), rect.height(), 0.0f, 0.0f, 1.0f, 1.0f);
            }
        }
    }

    private void renderUsageIndicators(EarlyLoadingCanvas<T> canvas, Frame<T> frame, EarlyLoadingLayout layout, float deltaSeconds) {
        UsageSnapshot snapshot = null;
        for (UsageIndicatorType type : USAGE_INDICATOR_ORDER) {
            UsageIndicatorOptions options = frame.options().usageIndicator(type);
            if (options.hidden() && !frame.preview()) {
                continue;
            }
            // The sampler only starts once an indicator is visible, so hidden indicators cost nothing
            if (snapshot == null) {
                if (this.usageSampler == null) {
                    this.usageSampler = new SystemUsageSampler();
                }
                snapshot = this.usageSampler.sample(frame.frameNanos());
            }
            renderUsageIndicator(canvas, frame, layout, type, options, snapshot, deltaSeconds);
        }
    }

    private void renderUsageIndicator(EarlyLoadingCanvas<T> canvas, Frame<T> frame, EarlyLoadingLayout layout, UsageIndicatorType type, UsageIndicatorOptions options, UsageSnapshot snapshot, float deltaSeconds) {
        UsageIndicatorState state = this.usageIndicatorStates.get(type);
        float targetUsage = Math.max(0.0f, type.usage(snapshot));
        state.displayedUsage += (targetUsage - state.displayedUsage) * Math.min(1.0f, deltaSeconds * USAGE_FOLLOW_SPEED);
        float usage = EarlyLoadingMath.clamp(state.displayedUsage, 0.0f, 1.0f);

        Rect rect = layout.usageIndicator(type);
        T background = frame.textures().usageIndicatorBackground(type);
        T fill = frame.textures().usageIndicatorFill(type);
        if (background != null) {
            canvas.texture(background, rect.x(), rect.y(), rect.width(), rect.height(), 0.0f, 0.0f, 1.0f, 1.0f);
            drawUsageFill(canvas, options, fill, rect.x(), rect.y(), rect.width(), rect.height(), usage);
        } else {
            // Without a background image, the bar gets a Vanilla-like frame and the fill sits inside of it
            float smallestSide = Math.min(rect.width(), rect.height());
            float border = Math.min(Math.max(1.0f, layout.uiScale()), smallestSide / 2.0f);
            float inset = Math.min(border * 2.0f, Math.max(0.0f, (smallestSide - 1.0f) / 2.0f));
            drawFrame(canvas, rect, border, options.frameColor());
            drawUsageFill(canvas, options, fill, rect.x() + inset, rect.y() + inset, rect.width() - inset * 2.0f, rect.height() - inset * 2.0f, usage);
        }

        // No text until the first sample is done, so the text doesn't show unknown values for the first frames
        if (snapshot == UsageSnapshot.UNKNOWN) {
            return;
        }
        // The text only changes with a new sample, so it doesn't get rebuilt every frame
        if (snapshot != state.textSnapshot || !options.text().equals(state.textTemplate)) {
            state.textSnapshot = snapshot;
            state.textTemplate = options.text();
            state.text = EarlyLoadingText.sanitize(type.formatText(options.text(), snapshot));
        }
        Rect textRect = drawTextBelow(canvas, layout, rect, state.text, options.textScale(), options.textColor());
        if (textRect != null) {
            layout.usageIndicatorTexts.put(type, textRect);
        }
    }

    private void drawUsageFill(EarlyLoadingCanvas<T> canvas, UsageIndicatorOptions options, @Nullable T fillTexture, float x, float y, float width, float height, float usage) {
        float fillWidth = width * usage;
        if (fillWidth <= 0.0f || height <= 0.0f) {
            return;
        }
        if (fillTexture != null) {
            canvas.texture(fillTexture, x, y, fillWidth, height, 0.0f, 0.0f, usage, 1.0f);
        } else {
            canvas.fill(x, y, fillWidth, height, options.fillColor(usage));
        }
    }

    private void renderLogger(EarlyLoadingCanvas<T> canvas, Frame<T> frame, EarlyLoadingLayout layout) {
        if (frame.options().logger().hidden() && !frame.preview()) {
            return;
        }
        this.loggerLines.clear();
        List<LoggerMessage> messages = frame.loggerMessages();
        for (int i = 0; i < messages.size() && this.loggerLines.size() < EarlyLoadingLayout.LOGGER_MAX_VISIBLE_LINES; i++) {
            LoggerMessage message = messages.get(i);
            float opacity = EarlyLoadingText.loggerLineOpacity(message.ageMillis(), i);
            if (opacity <= MIN_LOGGER_LINE_OPACITY) {
                continue;
            }
            String text = EarlyLoadingText.sanitizeLogMessage(message.text());
            if (!text.isEmpty()) {
                this.loggerLines.add(new LoggerLine(text, opacity));
            }
        }
        if (this.loggerLines.isEmpty()) {
            return;
        }
        float scale = layout.loggerTextScale();
        float lineHeight = layout.loggerLineHeight();
        float margin = EarlyLoadingLayout.LOGGER_MARGIN * scale;
        float x = layout.loggerX();
        // Lines grow upwards from the bottom of the logger, with the newest line at the bottom
        float top = Math.max(margin, layout.loggerBottom() - this.loggerLines.size() * lineHeight);
        float widestLine = 0.0f;
        int textColor = frame.options().logger().textColor();
        for (int i = 0; i < this.loggerLines.size(); i++) {
            LoggerLine line = this.loggerLines.get(this.loggerLines.size() - 1 - i);
            canvas.text(line.text(), x, top + i * lineHeight, scale, EarlyLoadingColors.multiplyAlpha(textColor, line.opacity()));
            widestLine = Math.max(widestLine, canvas.textWidth(line.text()) * scale);
        }
        float areaHeight = EarlyLoadingLayout.LOGGER_MAX_VISIBLE_LINES * lineHeight;
        layout.logger = new Rect(x, layout.loggerBottom() - areaHeight, widestLine, areaHeight);
    }

    /**
     * Draws a text centered below the given element.
     *
     * @return Where the text got drawn, or {@code null} if the text is empty.
     */
    @Nullable
    private Rect drawTextBelow(EarlyLoadingCanvas<T> canvas, EarlyLoadingLayout layout, Rect element, String text, float textScale, int color) {
        if (text.isEmpty()) {
            return null;
        }
        float scale = layout.textScale() * textScale;
        float textWidth = canvas.textWidth(text) * scale;
        float x = element.x() + element.width() / 2.0f - textWidth / 2.0f;
        float y = element.bottom() + EarlyLoadingLayout.TEXT_SPACING * layout.uiScale();
        canvas.text(text, x, y, scale, color);
        return new Rect(x, y, textWidth, canvas.lineHeight() * scale);
    }

    private void drawFrame(EarlyLoadingCanvas<T> canvas, Rect rect, float border, int color) {
        float innerWidth = Math.max(0.0f, rect.width() - border * 2.0f);
        canvas.fill(rect.x(), rect.y(), border, rect.height(), color);
        canvas.fill(rect.right() - border, rect.y(), border, rect.height(), color);
        canvas.fill(rect.x() + border, rect.y(), innerWidth, border, color);
        canvas.fill(rect.x() + border, rect.bottom() - border, innerWidth, border, color);
    }

    /**
     * Stops the usage sampling.
     */
    @Override
    public void close() {
        if (this.usageSampler != null) {
            this.usageSampler.close();
            this.usageSampler = null;
        }
    }

    /**
     * Everything one frame of the early window gets rendered from.
     *
     * @param backgroundColor The ARGB color behind everything, see {@link EarlyLoadingOptions#backgroundColor(boolean)}.
     * @param loggerMessages The latest messages for the logger overlay, the newest first.
     * @param preview If the frame is for the editor preview. The preview also renders hidden elements, so they stay editable.
     */
    public record Frame<T extends EarlyLoadingCanvas.Texture>(@NotNull EarlyLoadingOptions options, @NotNull Viewport viewport, @NotNull EarlyLoadingTextures<T> textures, int backgroundColor, @NotNull EarlyLoadingProgress progress, @NotNull List<LoggerMessage> loggerMessages, boolean preview, long frameNanos) {
    }

    /**
     * A message of the logger overlay.
     */
    public record LoggerMessage(@NotNull String text, int ageMillis) {
    }

    private record LoggerLine(String text, float opacity) {
    }

    /**
     * Thickness of the frame of the Vanilla-like bar, and how far its fill is away from the bar edges. Matches the bar of Minecraft's loading screen,
     * which has a frame of one GUI pixel and a gap of one more pixel between frame and fill.
     */
    private record FrameMetrics(float border, float horizontalInset, float verticalInset) {

        private static FrameMetrics of(Rect rect, float pixelScale) {
            float safeWidth = Math.max(1.0f, rect.width());
            float safeHeight = Math.max(1.0f, rect.height());
            float border = Math.min(Math.min(safeWidth, safeHeight) / 2.0f, pixelScale);
            float horizontalInset = Math.min(safeWidth / 2.0f, Math.max(border, pixelScale * 2.0f));
            float verticalInset = Math.min(safeHeight / 2.0f, Math.max(border, pixelScale * 2.0f));
            // Tiny bars get thinner insets, so their fill stays visible
            if (safeWidth - horizontalInset * 2.0f < 1.0f) {
                horizontalInset = Math.min(safeWidth / 2.0f, Math.max(border, (safeWidth - 1.0f) / 2.0f));
            }
            if (safeHeight - verticalInset * 2.0f < 1.0f) {
                verticalInset = Math.min(safeHeight / 2.0f, Math.max(border, (safeHeight - 1.0f) / 2.0f));
            }
            return new FrameMetrics(border, horizontalInset, verticalInset);
        }

    }

    private static final class UsageIndicatorState {

        private float displayedUsage;
        @Nullable
        private UsageSnapshot textSnapshot;
        @Nullable
        private String textTemplate;
        private String text = "";

    }

}
