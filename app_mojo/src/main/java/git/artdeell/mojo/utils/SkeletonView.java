package git.artdeell.mojo.utils;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.color.MaterialColors;

/** Skeleton handoff: card shaped placeholders with a shimmer while the first results load */
public class SkeletonView extends View {
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public SkeletonView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    /** Shows the placeholders, or fades them away to hand over to the real content */
    public void setLoading(boolean loading) {
        animate().cancel();
        if (loading) {
            if (!AnimationManager.isEnabled(getContext(), AnimationManager.TYPE_CONTENT)) return;
            setAlpha(1f);
            setVisibility(VISIBLE);
        } else if (getVisibility() == VISIBLE) {
            animate().alpha(0f).setDuration(220).withEndAction(() -> setVisibility(GONE)).start();
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float dp = getResources().getDisplayMetrics().density;
        int base = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface);
        int dim = ColorUtils.setAlphaComponent(base, 24), light = ColorUtils.setAlphaComponent(base, 52);
        float shift = (SystemClock.uptimeMillis() % 1200) / 1200f * getWidth() * 2 - getWidth();
        mPaint.setShader(new LinearGradient(shift, 0, shift + getWidth(), 0,
                new int[]{dim, light, dim}, null, Shader.TileMode.CLAMP));
        float side = 12 * dp;
        for (float top = 76 * dp; top + 64 * dp < getHeight(); top += 80 * dp) {
            canvas.drawRoundRect(side, top, side + 64 * dp, top + 64 * dp, 16 * dp, 16 * dp, mPaint);
            float text = side + 76 * dp;
            canvas.drawRoundRect(text, top + 8 * dp, getWidth() * 0.6f, top + 24 * dp, 8 * dp, 8 * dp, mPaint);
            canvas.drawRoundRect(text, top + 36 * dp, getWidth() - side, top + 50 * dp, 7 * dp, 7 * dp, mPaint);
        }
        postInvalidateOnAnimation();
    }
}
