package com.kdt;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.View;
import android.widget.SeekBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;

/**
 * SeekBar with the Material 3 Expressive slider look: a split track, a bar shaped handle
 * and a stop dot. A layout which sets its own progressDrawable only gets the handle.
 * The design follows the sliders of Metrolist (https://github.com/metrolistgroup/metrolist).
 */
public class ExpressiveSeekBar extends SeekBar {

    public ExpressiveSeekBar(Context context) {
        super(context);
        applyLook(null);
    }

    public ExpressiveSeekBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        applyLook(attrs);
    }

    public ExpressiveSeekBar(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        applyLook(attrs);
    }

    private void applyLook(@Nullable AttributeSet attrs) {
        float density = getResources().getDisplayMetrics().density;
        int primary = MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary,
                0xFF8FDBF8);

        GradientDrawable handle = new GradientDrawable();
        handle.setColor(primary);
        handle.setCornerRadius(2 * density);
        handle.setSize(Math.round(4 * density), Math.round(28 * density));
        setThumb(handle);
        setSplitTrack(false);

        boolean ownTrack = attrs != null && attrs.getAttributeValue(
                "http://schemas.android.com/apk/res/android", "progressDrawable") != null;
        if (ownTrack) return;

        int inactive = MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorSurfaceContainerHighest, 0xFF464646);
        setProgressDrawable(new TrackDrawable(density, primary, inactive));
        int side = Math.round(8 * density);
        int vertical = Math.round(4 * density);
        setPadding(side, vertical, side, vertical);
    }

    /** The level of the drawable is the progress, from 0 to 10000 */
    private static class TrackDrawable extends Drawable {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path mPath = new Path();
        private final RectF mRect = new RectF();
        private final float mDensity;
        private final int mActive;
        private final int mInactive;
        private int mAlpha = 255;

        TrackDrawable(float density, int active, int inactive) {
            mDensity = density;
            mActive = active;
            mInactive = inactive;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect bounds = getBounds();
            float half = 5 * mDensity;
            float inner = 2 * mDensity;
            // Space between the middle of the handle and the end of each track part
            float gap = 7 * mDensity;
            float top = bounds.exactCenterY() - half;
            float bottom = bounds.exactCenterY() + half;
            // The ends go past the bounds so they line up with the ends of the handle travel
            float start = bounds.left - 4 * mDensity;
            float end = bounds.right + 4 * mDensity;
            float fraction = getLevel() / 10000f;
            boolean rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            float handle = bounds.left + (rtl ? 1 - fraction : fraction) * bounds.width();

            drawPart(canvas, start, top, handle - gap, bottom, half, inner,
                    rtl ? mInactive : mActive);
            drawPart(canvas, handle + gap, top, end, bottom, inner, half,
                    rtl ? mActive : mInactive);

            float dot = rtl ? start + half : end - half;
            if (Math.abs(dot - handle) > gap) {
                setPaintColor(mActive);
                canvas.drawCircle(dot, bounds.exactCenterY(), 2 * mDensity, mPaint);
            }
        }

        private void drawPart(Canvas canvas, float left, float top, float right, float bottom,
                              float leftRadius, float rightRadius, int color) {
            if (right - left <= 0) return;
            mRect.set(left, top, right, bottom);
            mPath.reset();
            mPath.addRoundRect(mRect, new float[]{leftRadius, leftRadius, rightRadius, rightRadius,
                    rightRadius, rightRadius, leftRadius, leftRadius}, Path.Direction.CW);
            setPaintColor(color);
            canvas.drawPath(mPath, mPaint);
        }

        private void setPaintColor(int color) {
            mPaint.setColor(color);
            mPaint.setAlpha((color >>> 24) * mAlpha / 255);
        }

        @Override
        protected boolean onLevelChange(int level) {
            invalidateSelf();
            return true;
        }

        @Override
        public int getIntrinsicHeight() {
            return Math.round(10 * mDensity);
        }

        @Override
        public void setAlpha(int alpha) {
            mAlpha = alpha;
            invalidateSelf();
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            mPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
