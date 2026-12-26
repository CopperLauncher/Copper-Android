package git.artdeell.mojo.prefs;

import android.annotation.SuppressLint;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceGroupAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;

/**
 * Draws each preference row as a rounded segment, the rows of a category form a group.
 * The design follows the settings of Metrolist (https://github.com/metrolistgroup/metrolist).
 */
@SuppressLint("RestrictedApi")
public class PreferenceCardDecoration extends RecyclerView.ItemDecoration {
    private final float mOuterRadius;
    private final float mInnerRadius;
    private final int mSide;
    private final int mSpace;
    private final int mGap;
    private final int mColor;
    private final int mRippleColor;

    public PreferenceCardDecoration(View view) {
        float density = view.getResources().getDisplayMetrics().density;
        mOuterRadius = 24 * density;
        mInnerRadius = 6 * density;
        mSide = Math.round(12 * density);
        mSpace = Math.round(4 * density);
        mGap = Math.round(2 * density);
        mColor = MaterialColors.getColor(view,
                com.google.android.material.R.attr.colorSurfaceContainerHigh);
        mRippleColor = MaterialColors.getColor(view,
                androidx.appcompat.R.attr.colorControlHighlight);
    }

    private static Preference itemAt(RecyclerView parent, int position) {
        RecyclerView.Adapter<?> adapter = parent.getAdapter();
        if (!(adapter instanceof PreferenceGroupAdapter)) return null;
        if (position < 0 || position >= adapter.getItemCount()) return null;
        return ((PreferenceGroupAdapter) adapter).getItem(position);
    }

    private static boolean isRow(Preference preference) {
        return preference != null && !(preference instanceof PreferenceCategory);
    }

    /** The back button always gets a card of its own */
    private static boolean joins(Preference preference, Preference neighbour) {
        return isRow(neighbour) && !(neighbour instanceof BackButtonPreference)
                && !(preference instanceof BackButtonPreference);
    }

    @Override
    public void getItemOffsets(@NonNull Rect outRect, @NonNull View view,
                               @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        int position = parent.getChildAdapterPosition(view);
        Preference preference = itemAt(parent, position);
        if (preference == null) return;
        outRect.left = mSide;
        outRect.right = mSide;
        if (!isRow(preference)) return;
        if (!joins(preference, itemAt(parent, position - 1))) outRect.top = mSpace;
        outRect.bottom = joins(preference, itemAt(parent, position + 1)) ? mGap : mSpace;
    }

    @Override
    public void onDraw(@NonNull Canvas canvas, @NonNull RecyclerView parent,
                       @NonNull RecyclerView.State state) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            int position = parent.getChildAdapterPosition(child);
            Preference preference = itemAt(parent, position);
            if (!isRow(preference)) continue;
            boolean first = !joins(preference, itemAt(parent, position - 1));
            boolean last = !joins(preference, itemAt(parent, position + 1));
            // Binding a row puts its stock background back, so this is checked on every draw
            if (child.getBackground() instanceof Segment
                    && ((Segment) child.getBackground()).matches(first, last)) continue;
            float top = first ? mOuterRadius : mInnerRadius;
            float bottom = last ? mOuterRadius : mInnerRadius;
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(mColor);
            shape.setCornerRadii(new float[]{top, top, top, top, bottom, bottom, bottom, bottom});
            child.setBackground(new Segment(mRippleColor, shape, first, last));
        }
    }

    /** Background of one row, the press ripple follows its corners */
    private static class Segment extends RippleDrawable {
        private final boolean mFirst;
        private final boolean mLast;

        Segment(int rippleColor, GradientDrawable shape, boolean first, boolean last) {
            super(ColorStateList.valueOf(rippleColor), shape, null);
            mFirst = first;
            mLast = last;
        }

        boolean matches(boolean first, boolean last) {
            return mFirst == first && mLast == last;
        }
    }
}
