package git.artdeell.mojo.prefs;

import android.content.Context;
import android.content.res.Configuration;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;

/**
 * M3 dialog with a text field which stays visible while the keyboard is open.
 * In landscape the keyboard leaves too little height for the usual title/field/buttons stack,
 * so the dialog becomes a single row pinned to the top of the screen.
 */
final class TypingDialog {
    interface Submit {
        /** @return true if the input was accepted and the dialog should close */
        boolean submit();
    }

    private TypingDialog() {}

    static AlertDialog show(@NonNull Context context, @Nullable CharSequence title,
                            @NonNull View content, @NonNull TextInputLayout field,
                            @NonNull Submit submit) {
        boolean compact = context.getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        float density = context.getResources().getDisplayMetrics().density;
        int small = Math.round(8 * density);
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context);
        MaterialButton cancel = null, ok = null;
        if (compact) {
            Context themed = builder.getContext();
            LinearLayout row = new LinearLayout(themed);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, small, 2 * small, small);
            row.addView(content, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            cancel = new MaterialButton(themed, null, androidx.appcompat.R.attr.borderlessButtonStyle);
            cancel.setText(android.R.string.cancel);
            row.addView(cancel);
            ok = new MaterialButton(themed);
            ok.setText(android.R.string.ok);
            row.addView(ok);
            if (field.getHint() == null) field.setHint(title);
            builder.setView(row).setBackgroundInsetTop(small).setBackgroundInsetBottom(small);
        } else {
            builder.setTitle(title).setView(content)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(android.R.string.ok, null);
        }

        AlertDialog dialog = builder.create();
        Window window = dialog.getWindow();
        if (window != null) {
            int mode = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE;
            if (compact) {
                window.setGravity(Gravity.TOP);
                mode |= WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
            }
            window.setSoftInputMode(mode);
        }
        dialog.show();

        Runnable accept = () -> {
            if (submit.submit()) dialog.dismiss();
        };
        // Replacing the listener after show() keeps the dialog open on invalid input
        View okButton = compact ? ok : dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        okButton.setOnClickListener(v -> accept.run());
        if (cancel != null) cancel.setOnClickListener(v -> dialog.dismiss());
        if (field.getEditText() != null) {
            field.getEditText().setOnEditorActionListener((v, actionId, event) -> {
                accept.run();
                return true;
            });
            field.getEditText().requestFocus();
        }
        return dialog;
    }
}
