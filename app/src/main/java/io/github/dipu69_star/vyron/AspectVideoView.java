package io.github.dipu69_star.vyron;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.VideoView;

/**
 * A VideoView that can optionally ignore the video's aspect ratio.
 *
 * Stock VideoView always preserves the video aspect ratio in onMeasure(),
 * which makes a true "stretch to fill" mode impossible through layout alone.
 * With stretch enabled this view simply takes the measured size it is given.
 * Crop mode does not need this: the view is sized larger than its container
 * with the video's own aspect ratio, and the parent clips the overflow.
 */
public class AspectVideoView extends VideoView {

    private boolean stretch = false;

    public AspectVideoView(Context context) {
        super(context);
    }

    public AspectVideoView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public AspectVideoView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public void setStretch(boolean stretch) {
        if (this.stretch != stretch) {
            this.stretch = stretch;
            requestLayout();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (stretch) {
            setMeasuredDimension(getDefaultSize(0, widthMeasureSpec),
                    getDefaultSize(0, heightMeasureSpec));
        } else {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }
}
