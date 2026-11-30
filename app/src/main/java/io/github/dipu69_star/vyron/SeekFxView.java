package io.github.dipu69_star.vyron;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.OvershootInterpolator;

/**
 * Circular double-tap seek effect (2.9): an expanding, fading circle
 * at the tap point with the seek delta ("−10s") and, when enabled,
 * the resulting position time drawn under it — modelled on the
 * reference player's circular seek overlay.
 *
 * Deliberately cheap: two pre-allocated paints, no allocation in
 * onDraw, a ~600 ms self-invalidating run, and the view is never
 * clickable, so touches fall through to the video surface below.
 */
public class SeekFxView extends View {

    private static final long DURATION_MS = 600;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final OvershootInterpolator overshoot = new OvershootInterpolator(1.6f);

    private float cx;
    private float cy;
    private float maxRadius;
    private long startMs;
    private boolean active;
    private boolean animated = true;   // false = static ring (ripple off)
    private boolean bouncy;
    private String line1 = "";
    private String line2;

    public SeekFxView(Context context) {
        super(context);
        init();
    }

    public SeekFxView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        float d = getResources().getDisplayMetrics().density;
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(0xFFFFFFFF);
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(2f * d);
        ringPaint.setColor(0xFFFFFFFF);
        textPaint.setColor(0xFFFFFFFF);
        textPaint.setTextSize(15f * d);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setShadowLayer(3f, 0f, 1.5f, 0xCC000000);
        setClickable(false);
        setFocusable(false);
    }

    /**
     * Shows the effect at (x, y) in this view's coordinates.
     * {@code line1} is the seek delta ("−10s" / "+10s"); {@code line2}
     * is the target position time, or null to hide it.
     */
    public void showFx(float x, float y, String line1, String line2,
                       boolean animated, boolean bouncy) {
        float d = getResources().getDisplayMetrics().density;
        this.cx = x;
        this.cy = y;
        this.line1 = line1 != null ? line1 : "";
        this.line2 = line2;
        this.animated = animated;
        this.bouncy = bouncy;
        this.maxRadius = 92f * d;
        this.startMs = SystemClock.uptimeMillis();
        this.active = true;
        setVisibility(VISIBLE);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!active) return;
        long elapsed = SystemClock.uptimeMillis() - startMs;
        float t = Math.min(1f, elapsed / (float) DURATION_MS);
        float radius;
        if (animated) {
            float eased = bouncy
                    ? overshoot.getInterpolation(t)
                    : 1f - (1f - t) * (1f - t); // ease-out quad
            radius = Math.max(6f, maxRadius * Math.min(1.15f, eased));
        } else {
            radius = maxRadius * 0.8f;
        }
        int alpha = Math.round(255f * (1f - t));
        fillPaint.setAlpha(Math.round(46f * (1f - t)));
        ringPaint.setAlpha(Math.round(190f * (1f - t)));
        canvas.drawCircle(cx, cy, radius, fillPaint);
        canvas.drawCircle(cx, cy, radius, ringPaint);
        float d = getResources().getDisplayMetrics().density;
        textPaint.setAlpha(alpha);
        // Anchored to the final radius so the label does not drift
        // while the circle is still expanding.
        float textY = cy + maxRadius + 24f * d;
        if (!line1.isEmpty()) {
            canvas.drawText(line1, cx, textY, textPaint);
            textY += 20f * d;
        }
        if (line2 != null && !line2.isEmpty()) {
            canvas.drawText(line2, cx, textY, textPaint);
        }
        if (t < 1f) {
            postInvalidateDelayed(16);
        } else {
            active = false;
            setVisibility(GONE);
        }
    }
}
