package git.artdeell.mojo.input.handleview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;

import git.artdeell.mojo.R;

/**
 * The rounded square settings button that opens the in-game menu. It can be dragged anywhere on the
 * screen, the spot is kept as a fraction of the free space so it survives rotation.
 */
public class DrawerPullButton extends View {
    private static final String PREFS = "game_ui";
    private static final String KEY_X = "drawer_pull_x";
    private static final String KEY_Y = "drawer_pull_y";

    private final Paint mBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int mSlop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
    private Drawable mIcon;
    private float mFractionX = -1f;
    private float mFractionY = -1f;
    private float mDownX, mDownY, mStartTx, mStartTy;
    private boolean mMoved;
    private boolean mMovable;

    public DrawerPullButton(Context context) {super(context); init();}
    public DrawerPullButton(Context context, @Nullable AttributeSet attrs) {super(context, attrs); init();}

    private void init() {
        mBackgroundPaint.setColor(Color.argb(150, 0, 0, 0));
        Drawable icon = ContextCompat.getDrawable(getContext(), R.drawable.ic_px_sliders);
        if (icon != null) {
            mIcon = DrawableCompat.wrap(icon.mutate());
            DrawableCompat.setTint(mIcon, Color.WHITE);
            mIcon.setAlpha(230);
        }
        setClickable(true);
        setContentDescription(getContext().getString(R.string.quick_setting_title));
        SharedPreferences prefs = getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        mFractionX = prefs.getFloat(KEY_X, -1f);
        mFractionY = prefs.getFloat(KEY_Y, -1f);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float radius = getResources().getDisplayMetrics().density * 14;
        canvas.drawRoundRect(0, 0, getWidth(), getHeight(), radius, radius, mBackgroundPaint);
        if (mIcon == null) return;
        int size = Math.round(getResources().getDisplayMetrics().density * 24);
        int left = (getWidth() - size) / 2;
        int top = (getHeight() - size) / 2;
        mIcon.setBounds(left, top, left + size, top + size);
        mIcon.draw(canvas);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        applyPosition();
    }

    /** Unmoved buttons sit in the third quarter of the top edge, moved ones where they were left. */
    private void applyPosition() {
        if (!(getParent() instanceof View) || mMoved) return;
        View parent = (View) getParent();
        float maxX = parent.getWidth() - getWidth();
        float maxY = parent.getHeight() - getHeight();
        if (maxX <= 0 || maxY <= 0) return;
        float margin = getResources().getDisplayMetrics().density * 8;
        float x = mFractionX < 0 ? parent.getWidth() * 0.75f - getWidth() / 2f : mFractionX * maxX;
        float y = mFractionY < 0 ? margin : mFractionY * maxY;
        setTranslationX(clamp(x - getLeft(), -getLeft(), maxX - getLeft()));
        setTranslationY(clamp(y - getTop(), -getTop(), maxY - getTop()));
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!(getParent() instanceof View)) return super.onTouchEvent(event);
        View parent = (View) getParent();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = event.getRawX();
                mDownY = event.getRawY();
                mStartTx = getTranslationX();
                mStartTy = getTranslationY();
                mMoved = false;
                // Docked in a tiny wrapper (the controls editor) there is nowhere to drag it to
                mMovable = parent.getWidth() > getWidth() * 2 && parent.getHeight() > getHeight() * 2;
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = event.getRawX() - mDownX;
                float dy = event.getRawY() - mDownY;
                if (mMovable && !mMoved && Math.hypot(dx, dy) > mSlop) mMoved = true;
                if (mMoved) {
                    float maxX = parent.getWidth() - getWidth();
                    float maxY = parent.getHeight() - getHeight();
                    setTranslationX(clamp(mStartTx + dx, -getLeft(), maxX - getLeft()));
                    setTranslationY(clamp(mStartTy + dy, -getTop(), maxY - getTop()));
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (mMoved) savePosition(parent); else performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (mMoved) savePosition(parent);
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    private void savePosition(View parent) {
        float maxX = parent.getWidth() - getWidth();
        float maxY = parent.getHeight() - getHeight();
        if (maxX <= 0 || maxY <= 0) return;
        mFractionX = clamp((getLeft() + getTranslationX()) / maxX, 0f, 1f);
        mFractionY = clamp((getTop() + getTranslationY()) / maxY, 0f, 1f);
        getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putFloat(KEY_X, mFractionX).putFloat(KEY_Y, mFractionY).apply();
    }
}
