package io.github.dipu69_star.vyron;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * The Music mode vinyl disc (3.1): a black record with groove rings
 * and the album art as its centre label (accent disc with the VYRON
 * wordmark when the file carries no art). Rotation is driven by the
 * player (a rotation animator tied to play state) — this view only
 * draws.
 */
public class VinylView extends View {

    private final Paint discPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint groovePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint holePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private Bitmap art;
    private int accentColor = Color.rgb(168, 85, 247);

    public VinylView(Context context) {
        super(context);
        init(context);
    }

    public VinylView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    private void init(Context context) {
        android.util.TypedValue tv = new android.util.TypedValue();
        if (context.getTheme().resolveAttribute(R.attr.vyronAccent, tv, true)) {
            accentColor = tv.data;
        }
        discPaint.setColor(Color.rgb(12, 12, 14));
        discPaint.setStyle(Paint.Style.FILL);
        groovePaint.setColor(Color.argb(70, 255, 255, 255));
        groovePaint.setStyle(Paint.Style.STROKE);
        groovePaint.setStrokeWidth(1.5f);
        labelPaint.setStyle(Paint.Style.FILL);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(android.graphics.Typeface.create(
                android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD));
        holePaint.setColor(Color.rgb(20, 16, 30));
        holePaint.setStyle(Paint.Style.FILL);
    }

    /** Album art for the centre label; null restores the placeholder. */
    public void setArt(Bitmap bitmap) {
        art = bitmap;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) return;
        float cx = w / 2f;
        float cy = h / 2f;
        float radius = Math.min(w, h) / 2f - 4f;

        // Disc + grooves.
        canvas.drawCircle(cx, cy, radius, discPaint);
        for (float r = radius * 0.98f; r > radius * 0.42f; r -= radius * 0.055f) {
            canvas.drawCircle(cx, cy, r, groovePaint);
        }

        // Centre label: album art clipped to a circle, or the accent
        // placeholder with the wordmark.
        float labelR = radius * 0.38f;
        if (art != null && !art.isRecycled()) {
            clipPath.reset();
            clipPath.addCircle(cx, cy, labelR, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clipPath);
            RectF dest = new RectF(cx - labelR, cy - labelR, cx + labelR, cy + labelR);
            canvas.drawBitmap(art, null, dest, null);
            canvas.restore();
        } else {
            labelPaint.setColor(accentColor);
            canvas.drawCircle(cx, cy, labelR, labelPaint);
            textPaint.setTextSize(labelR * 0.42f);
            canvas.drawText("VYRON", cx, cy + labelR * 0.15f, textPaint);
        }

        // Spindle hole.
        canvas.drawCircle(cx, cy, radius * 0.045f, holePaint);
    }
}
