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
import de.keksuccino.drippyloadingscreen.earlyshared.startup.StartupStatus;
import de.keksuccino.drippyloadingscreen.earlyshared.util.EarlyLoadingColors;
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

    private static final float USAGE_FOLLOW_SPEED = 6.0f;
    private static final float MIN_LOGGER_LINE_OPACITY = 0.01f;
    private static final int LOGGER_LINE_SPACING = 1;
    /** Overlap of both halves of the Mojang Studios logo, the same as in Minecraft's loading screen. */
    private static final float MOJANG_LOGO_U_OVERLAP = 0.0625f;
    /** The memory indicator gets rendered first, so the CPU indicator is on top when both overlap. */
    private static final UsageIndicatorType[] USAGE_INDICATOR_ORDER = {UsageIndicatorType.MEMORY, UsageIndicatorType.CPU};

    private final EnumMap<UsageIndicatorType, UsageIndicatorState> usageIndicatorStates = new EnumMap<>(UsageIndicatorType.class);
    private final List<LoggerLine> loggerLines = new ArrayList<>(EarlyLoadingLayout.LOGGER_MAX_VISIBLE_LINES);
    private final BarText barText = new BarText();
    @Nullable
    private SystemUsageSampler usageSampler;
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
        int leftWidth = (int) rect.width() / 2;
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
        float progress = frame.progress().displayedProgress();
        drawBar(canvas, rect, progress, frame.textures().barBackground(), frame.textures().barProgress(), options.frameColor(), options.fillColor());
        if (options.showText()) {
            layout.barText = drawTextBelow(canvas, layout, rect, this.barText.get(options.text(), progress, frame.status()), options.textScale(), options.textColor());
        }
    }

    /**
     * Draws a bar. Without a background image, it looks exactly like the progress bar of Minecraft's loading screen: a frame of one pixel with rounded
     * corners, a gap of one pixel, and the fill inside of it.
     *
     * @param fillTexture Gets cut at the progress instead of squished.
     */
    private void drawBar(EarlyLoadingCanvas<T> canvas, Rect rect, float progress, @Nullable T backgroundTexture, @Nullable T fillTexture, int frameColor, int fillColor) {
        int x0 = (int) rect.x();
        int y0 = (int) rect.y();
        int x1 = (int) rect.right();
        int y1 = (int) rect.bottom();
        int width = x1 - x0;
        if (backgroundTexture != null) {
            canvas.texture(backgroundTexture, x0, y0, width, y1 - y0, 0.0f, 0.0f, 1.0f, 1.0f);
            int filled = Math.round(width * progress);
            if (filled > 0 && fillTexture != null) {
                canvas.texture(fillTexture, x0, y0, filled, y1 - y0, 0.0f, 0.0f, filled / (float) width, 1.0f);
            } else if (filled > 0) {
                canvas.fill(x0, y0, filled, y1 - y0, fillColor);
            }
            return;
        }
        // The exact math of LoadingOverlay#extractProgressBar
        int fillRight = x0 + (int) Math.ceil((width - 2) * progress);
        if (fillTexture != null) {
            int innerWidth = width - 4;
            int filled = fillRight - (x0 + 2);
            if (filled > 0 && innerWidth > 0) {
                canvas.texture(fillTexture, x0 + 2, y0 + 2, filled, y1 - y0 - 4, 0.0f, 0.0f, Math.min(1.0f, filled / (float) innerWidth), 1.0f);
            }
        } else {
            fillArea(canvas, x0 + 2, y0 + 2, fillRight, y1 - 2, fillColor);
        }
        fillArea(canvas, x0 + 1, y0, x1 - 1, y0 + 1, frameColor);
        fillArea(canvas, x0 + 1, y1, x1 - 1, y1 - 1, frameColor);
        fillArea(canvas, x0, y0, x0 + 1, y1, frameColor);
        fillArea(canvas, x1, y0, x1 - 1, y1, frameColor);
    }

    /**
     * Fills the area between two corners like Minecraft's {@code GuiGraphics#fill}, which also accepts the corners in reverse order.
     */
    private void fillArea(EarlyLoadingCanvas<T> canvas, int xA, int yA, int xB, int yB, int color) {
        int left = Math.min(xA, xB);
        int top = Math.min(yA, yB);
        int right = Math.max(xA, xB);
        int bottom = Math.max(yA, yB);
        if (right > left && bottom > top) {
            canvas.fill(left, top, right - left, bottom - top, color);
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
        float usage = Math.max(0.0f, Math.min(1.0f, state.displayedUsage));
        Rect rect = layout.usageIndicator(type);
        drawBar(canvas, rect, usage, frame.textures().usageIndicatorBackground(type), frame.textures().usageIndicatorFill(type), options.frameColor(), options.fillColor(usage));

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
        float scale = layout.textScale(frame.options().logger().textScale());
        float lineHeight = (canvas.lineHeight() + LOGGER_LINE_SPACING) * scale;
        float x = layout.loggerX();
        // Lines grow upwards from the bottom of the logger, with the newest line at the bottom
        float top = layout.loggerBottom() - this.loggerLines.size() * lineHeight;
        float widestLine = 0.0f;
        int textColor = frame.options().logger().textColor();
        for (int i = 0; i < this.loggerLines.size(); i++) {
            LoggerLine line = this.loggerLines.get(this.loggerLines.size() - 1 - i);
            canvas.text(line.text(), x, layout.snap(top + i * lineHeight), scale, EarlyLoadingColors.multiplyAlpha(textColor, line.opacity()));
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
        float scale = layout.textScale(textScale);
        float textWidth = canvas.textWidth(text) * scale;
        float x = layout.snap(element.centerX() - textWidth / 2.0f);
        float y = element.bottom() + EarlyLoadingLayout.TEXT_SPACING;
        canvas.text(text, x, y, scale, color);
        return new Rect(x, y, textWidth, canvas.lineHeight() * scale);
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
     * @param status What is known about the game start, for the placeholders of the progress bar text.
     * @param loggerMessages The latest messages for the logger overlay, the newest first.
     * @param preview If the frame is for the editor preview. The preview also renders hidden elements, so they stay editable.
     */
    public record Frame<T extends EarlyLoadingCanvas.Texture>(@NotNull EarlyLoadingOptions options, @NotNull Viewport viewport, @NotNull EarlyLoadingTextures<T> textures, int backgroundColor, @NotNull EarlyLoadingProgress progress, @NotNull StartupStatus status, @NotNull List<LoggerMessage> loggerMessages, boolean preview, long frameNanos) {
    }

    /**
     * A message of the logger overlay.
     */
    public record LoggerMessage(@NotNull String text, int ageMillis) {
    }

    private record LoggerLine(String text, float opacity) {
    }

    /**
     * The text below the progress bar. It only gets rebuilt when one of its values changes, not every frame.
     */
    private static final class BarText {

        @Nullable
        private String template;
        private int percent = -1;
        private String phase = "";
        private int step;
        private int steps;
        private int eta;
        private String text = "";

        private String get(String template, float progress, StartupStatus status) {
            int newPercent = EarlyLoadingText.progressPercent(progress);
            if (!template.equals(this.template) || newPercent != this.percent || !status.phase().equals(this.phase) || status.step() != this.step || status.steps() != this.steps || status.etaSeconds() != this.eta) {
                this.template = template;
                this.percent = newPercent;
                this.phase = status.phase();
                this.step = status.step();
                this.steps = status.steps();
                this.eta = status.etaSeconds();
                this.text = EarlyLoadingText.sanitize(EarlyLoadingText.formatProgressText(template, progress, status));
            }
            return this.text;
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
