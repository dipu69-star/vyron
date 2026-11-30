package io.github.dipu69_star.vyron;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.View;

import java.util.Random;

/**
 * Season effects overlay (2.6): gentle falling snow (winter) or
 * slowly rising embers (summer) over the library screens. Lives on
 * MainActivity only — never in the player, never over video.
 *
 * Performance contract (the no-lag rule):
 *   - at most {@link #MAX_PARTICLES} particles, all preallocated in
 *     fixed arrays — no allocation in the draw or animation path;
 *   - one shared {@link Paint}, plain circles only (no blur, no
 *     shadows, no gradients);
 *   - a single Choreographer callback that runs only while the
 *     host activity is resumed and an effect is on; it stops the
 *     moment the activity pauses or the effect is switched off;
 *   - the view is not clickable or focusable and never intercepts
 *     touches, so it cannot affect scrolling or input.
 */
public class SeasonOverlay extends View {

    public static final int MODE_OFF = 0;
    public static final int MODE_SNOW = 1;
    public static final int MODE_EMBERS = 2;

    private static final int MAX_PARTICLES = 36;
    private static final int SNOW_COUNT = 32;
    private static final int EMBER_COUNT = 26;

    private static final int[] EMBER_SHADES = {
            0xFFB84D, 0xFF9E3D, 0xFFC46B, 0xFF8A2E, 0xFFD18A
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random();
    private final float density;

    private final float[] px = new float[MAX_PARTICLES];
    private final float[] py = new float[MAX_PARTICLES];
    private final float[] pr = new float[MAX_PARTICLES];
    private final float[] pSpeed = new float[MAX_PARTICLES];
    private final float[] pPhase = new float[MAX_PARTICLES];
    private final int[] pAlpha = new int[MAX_PARTICLES];
    private final int[] pShade = new int[MAX_PARTICLES];

    private int mode = MODE_OFF;
    private int count = 0;
    private boolean running;
    private boolean seeded;
    private long lastFrameNs;

    private final Choreographer.FrameCallback frameCallback =
            new Choreographer.FrameCallback() {
                @Override
                public void doFrame(long frameTimeNs) {
                    if (!running) return;
                    float dt = lastFrameNs == 0 ? 0.016f
                            : Math.min(0.05f,
                                    (frameTimeNs - lastFrameNs) / 1_000_000_000f);
                    lastFrameNs = frameTimeNs;
                    step(dt, frameTimeNs / 1_000_000f);
                    invalidate();
                    Choreographer.getInstance().postFrameCallback(this);
                }
            };

    public SeasonOverlay(Context context) {
        this(context, null);
    }

    public SeasonOverlay(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        paint.setStyle(Paint.Style.FILL);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Maps an AppSettings season key ("winter"/"summer"/"off") to a mode. */
    public void setMode(String effectiveSeason) {
        int m = AppSettings.SEASON_WINTER.equals(effectiveSeason) ? MODE_SNOW
                : AppSettings.SEASON_SUMMER.equals(effectiveSeason) ? MODE_EMBERS
                : MODE_OFF;
        if (m == mode) return;
        mode = m;
        seeded = false;
        if (mode == MODE_OFF) {
            stop();
        } else if (getWidth() > 0 && getHeight() > 0) {
            seed();
        }
        invalidate();
    }

    public int mode() {
        return mode;
    }

    /** Starts the animation (host activity resumed). No-op when off. */
    public void start() {
        if (mode == MODE_OFF || running) return;
        if (!seeded && getWidth() > 0 && getHeight() > 0) seed();
        running = true;
        lastFrameNs = 0;
        Choreographer.getInstance().postFrameCallback(frameCallback);
    }

    /** Stops the animation (host activity paused, or effect off). */
    public void stop() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(frameCallback);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (mode != MODE_OFF && w > 0 && h > 0) seed();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    /** (Re)creates all particle state for the current mode and size. */
    private void seed() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        count = mode == MODE_SNOW ? SNOW_COUNT : EMBER_COUNT;
        for (int i = 0; i < count; i++) {
            px[i] = random.nextFloat() * w;
            py[i] = random.nextFloat() * h;
            pPhase[i] = random.nextFloat() * (float) (Math.PI * 2);
            if (mode == MODE_SNOW) {
                pr[i] = (1.2f + random.nextFloat() * 1.7f) * density;
                pSpeed[i] = (17f + random.nextFloat() * 27f) * density;
                pAlpha[i] = 70 + random.nextInt(100);
            } else {
                pr[i] = (1.0f + random.nextFloat() * 1.3f) * density;
                pSpeed[i] = (12f + random.nextFloat() * 20f) * density;
                pAlpha[i] = 90 + random.nextInt(110);
                pShade[i] = random.nextInt(EMBER_SHADES.length);
            }
        }
        seeded = true;
    }

    /** Advances every particle by dt seconds. No allocation. */
    private void step(float dt, float timeMs) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0 || !seeded) return;
        for (int i = 0; i < count; i++) {
            float sway = (float) Math.sin(timeMs * 0.0011f + pPhase[i]);
            if (mode == MODE_SNOW) {
                py[i] += pSpeed[i] * dt;
                px[i] += sway * 9f * density * dt;
                if (py[i] - pr[i] > h) {
                    py[i] = -pr[i];
                    px[i] = random.nextFloat() * w;
                }
            } else {
                py[i] -= pSpeed[i] * dt;
                px[i] += sway * 6f * density * dt;
                if (py[i] + pr[i] < 0) {
                    py[i] = h + pr[i];
                    px[i] = random.nextFloat() * w;
                }
            }
            if (px[i] < -4) px[i] = w + 4;
            if (px[i] > w + 4) px[i] = -4;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (mode == MODE_OFF || !seeded) return;
        long now = System.currentTimeMillis();
        for (int i = 0; i < count; i++) {
            if (mode == MODE_SNOW) {
                paint.setColor(0xFFFFFF);
                paint.setAlpha(pAlpha[i]);
            } else {
                // Ember flicker: alpha breathes around the base value.
                float flicker = 0.72f + 0.28f
                        * (float) Math.sin(now * 0.006f + pPhase[i] * 3f);
                paint.setColor(EMBER_SHADES[pShade[i]]);
                paint.setAlpha(Math.max(20,
                        Math.min(255, (int) (pAlpha[i] * flicker))));
            }
            canvas.drawCircle(px[i], py[i], pr[i], paint);
        }
        paint.setAlpha(255);
    }
}
