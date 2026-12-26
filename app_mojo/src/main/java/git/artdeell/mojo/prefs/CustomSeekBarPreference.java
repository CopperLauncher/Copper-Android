package git.artdeell.mojo.prefs;

import git.artdeell.mojo.utils.ThemeColors;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.preference.PreferenceViewHolder;
import androidx.preference.SeekBarPreference;

import git.artdeell.mojo.R;

public class CustomSeekBarPreference extends SeekBarPreference {

    /** The suffix displayed */
    private String mSuffix = "";
    /** Custom minimum value to provide the same behavior as the usual setMin */
    private int mMin;
    /** The textview associated by default to the preference */
    private TextView mTextView;
    /** Seekbar increment in case the max gets set */
    private final int mIncrement;
    /** Called when the preference row (not the slider itself) is tapped */
    private OnRowClickListener mRowClickListener;

    /** Turns the slider value into the shown text, replaces the suffix */
    public interface ValueFormatter {
        String format(int value);
    }

    private ValueFormatter mFormatter;

    /** Lets the owner react to a tap on the row, e.g. to open a dialog for typing the value */
    public interface OnRowClickListener {
        void onRowClick(CustomSeekBarPreference preference);
    }


    @SuppressLint("PrivateResource")
    public CustomSeekBarPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
        try (TypedArray a = context.obtainStyledAttributes(
                attrs, R.styleable.SeekBarPreference, defStyleAttr, defStyleRes)) {
            mMin = a.getInt(R.styleable.SeekBarPreference_min, 0);
            mIncrement = a.getInt(R.styleable.SeekBarPreference_seekBarIncrement, 0);
        }
        setLayoutResource(R.layout.preference_slider);
    }

    public CustomSeekBarPreference(Context context, AttributeSet attrs, int defStyleAttr) {
        this(context, attrs, defStyleAttr, 0);
    }

    public CustomSeekBarPreference(Context context, AttributeSet attrs) {
        this(context, attrs, R.attr.seekBarPreferenceStyle);
    }

    @SuppressWarnings("unused") public CustomSeekBarPreference(Context context) {
        this(context, null);
    }

    @Override
    public void setMin(int min) {
        //Note: since the max (setMax is a final function) is not taken into account properly, setting the min over the max may produce funky results
        super.setMin(min);
        if (min != mMin) mMin = min;
    }


    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder view) {
        super.onBindViewHolder(view);
        TextView titleTextView = (TextView) view.findViewById(android.R.id.title);
        titleTextView.setTextColor(ThemeColors.onSurface(titleTextView.getContext()));

        // The preference is not selectable (so the slider keeps working), which makes the
        // framework mark the row as non-clickable. Make it clickable again for the row itself;
        // touches on the slider are still consumed by the slider.
        view.itemView.setClickable(true);
        view.itemView.setOnClickListener(v -> {
            if (!isEnabled()) return;
            if (mRowClickListener != null) mRowClickListener.onRowClick(this);
            else SliderValueDialog.show(getContext(), getTitle(), getValue(), mMin, getMax(), this::setValue);
        });

        TextView summaryView = (TextView) view.findViewById(android.R.id.summary);
        if (summaryView != null) {
            CharSequence summary = getSummary();
            String hint = getContext().getString(R.string.slider_tap_hint);
            summaryView.setVisibility(View.VISIBLE);
            summaryView.setText(TextUtils.isEmpty(summary) ? hint : summary + "\n" + hint);
        }

        mTextView = (TextView) view.findViewById(R.id.seekbar_value);
        mTextView.setTextAlignment(View.TEXT_ALIGNMENT_TEXT_START);
        SeekBar seekBar = (SeekBar) view.findViewById(R.id.seekbar);

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {

            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                progress += mMin;
                progress = progress / getSeekBarIncrement();
                progress = progress * getSeekBarIncrement();
                progress -= mMin;

                showValue(progress + mMin);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {

                int progress = seekBar.getProgress() + mMin;
                progress /= getSeekBarIncrement();
                progress *= getSeekBarIncrement();
                progress -= mMin;

                if (callChangeListener(progress + mMin)) setValue(progress + mMin);
                showValue(getValue());
            }
        });

        showValue(getValue());
    }

    private void showValue(int value) {
        if (mFormatter != null) {
            mTextView.setText(mFormatter.format(value));
        } else {
            mTextView.setText(String.valueOf(value));
            updateTextViewWithSuffix();
        }
    }

    public void setValueFormatter(ValueFormatter formatter) {
        mFormatter = formatter;
        notifyChanged();
    }

    /** Sets the listener notified when the preference row is tapped, or null to disable it */
    public void setOnRowClickListener(OnRowClickListener listener) {
        mRowClickListener = listener;
        notifyChanged();
    }

    /** @return the minimum value, as configured through the XML attribute or {@link #setMin(int)} */
    public int getMinValue() {
        return mMin;
    }

    /**
     * Set a suffix to be appended on the TextView associated to the value
     * @param suffix The suffix to append as a String
     */
    public void setSuffix(String suffix) {
        this.mSuffix = suffix;
    }

    /**
     * Convenience function to set both min and max at the same time.
     * @param min The minimum value
     * @param max The maximum value
     */
    public void setRange(int min, int max){
        setMin(min);
        setMaxKeepIncrement(max);
    }

    public void setMaxKeepIncrement(int max) {
        super.setMax(max);
        setSeekBarIncrement(mIncrement);
    }


    private void updateTextViewWithSuffix(){
        if(!mTextView.getText().toString().endsWith(mSuffix)){
            mTextView.setText(String.format("%s%s", mTextView.getText(), mSuffix));
        }
    }
}
