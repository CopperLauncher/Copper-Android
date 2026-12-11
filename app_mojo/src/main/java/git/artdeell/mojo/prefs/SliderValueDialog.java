package git.artdeell.mojo.prefs;

import android.content.Context;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.SeekBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import git.artdeell.mojo.R;

/** Lets the user type the value of a slider, opened by tapping the text next to it */
public final class SliderValueDialog {

    public interface OnValueListener {
        void onValue(int value);
    }

    public interface ValueSource {
        int get();
    }

    private SliderValueDialog() {}

    public static void show(@NonNull Context context, @Nullable CharSequence title, int current,
                            int min, int max, @NonNull OnValueListener listener) {
        float density = context.getResources().getDisplayMetrics().density;
        TextInputLayout layout = new TextInputLayout(context);
        TextInputEditText input = new TextInputEditText(layout.getContext());
        input.setInputType(InputType.TYPE_CLASS_NUMBER
                | (min < 0 ? InputType.TYPE_NUMBER_FLAG_SIGNED : 0));
        input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setSingleLine(true);
        input.setText(String.valueOf(current));
        layout.addView(input);
        layout.setHelperText(context.getString(R.string.slider_value_range, min, max));

        FrameLayout frame = new FrameLayout(context);
        int side = Math.round(24 * density);
        frame.setPadding(side, Math.round(8 * density), side, 0);
        frame.addView(layout);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(title)
                .setView(frame)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        // Set after showing, so that a value out of range doesn't close the dialog
        dialog.setOnShowListener(d -> {
            Runnable submit = () -> {
                try {
                    int value = Integer.parseInt(String.valueOf(input.getText()).trim());
                    if (value >= min && value <= max) {
                        listener.onValue(value);
                        dialog.dismiss();
                        return;
                    }
                } catch (NumberFormatException ignored) {}
                layout.setError(context.getString(R.string.slider_value_range, min, max));
            };
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> submit.run());
            input.setOnEditorActionListener((v, actionId, event) -> {
                submit.run();
                return true;
            });
            input.selectAll();
            input.requestFocus();
        });
        dialog.show();
    }

    /** Makes a text open the dialog, with the range given by the caller */
    public static void attach(@NonNull View tapTarget, @Nullable CharSequence title, int min, int max,
                              @NonNull ValueSource current, @NonNull OnValueListener listener) {
        tapTarget.setOnClickListener(v ->
                show(v.getContext(), title, current.get(), min, max, listener));
    }

    /**
     * For a slider whose listener applies every change, also the ones made from code.
     * @param offset what is added to the progress of the slider to get the shown value
     */
    public static void attach(@NonNull View tapTarget, @Nullable CharSequence title,
                              @NonNull SeekBar bar, int offset) {
        tapTarget.setOnClickListener(v -> show(v.getContext(), title, bar.getProgress() + offset,
                offset, bar.getMax() + offset, value -> bar.setProgress(value - offset)));
    }
}
