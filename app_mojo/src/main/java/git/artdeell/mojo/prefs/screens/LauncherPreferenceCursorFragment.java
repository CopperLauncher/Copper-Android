package git.artdeell.mojo.prefs.screens;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.preference.Preference;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.slider.Slider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import git.artdeell.mojo.R;
import git.artdeell.mojo.game.platform.cursor.CursorShape;
import git.artdeell.mojo.game.platform.cursor.CursorUtils;
import git.artdeell.mojo.prefs.LauncherPreferences;

/** Lets the user replace the image and hotspot of each standard cursor */
public class LauncherPreferenceCursorFragment extends LauncherPreferenceFragment {
    private static final String STATE_SHAPE = "cursor_shape";

    private CursorShape mPickingShape;
    private final ActivityResultLauncher<String> mPicker = registerForActivityResult(
            new ActivityResultContracts.GetContent(), this::onImagePicked);

    @Override
    public void onCreatePreferences(Bundle b, String str) {
        if(b != null && b.getString(STATE_SHAPE) != null) {
            mPickingShape = CursorShape.valueOf(b.getString(STATE_SHAPE));
        }
        addPreferencesFromResource(R.xml.pref_cursor);
        for(CursorShape shape : CursorShape.values()) {
            requirePreference("cursor_" + shape.key, Preference.class).setOnPreferenceClickListener(p -> {
                showOptions(shape);
                return true;
            });
            refresh(shape);
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if(mPickingShape != null) outState.putString(STATE_SHAPE, mPickingShape.name());
    }

    private void showOptions(CursorShape shape) {
        CharSequence[] options = {
                getString(R.string.cursor_option_image),
                getString(R.string.cursor_option_hotspot),
                getString(R.string.cursor_option_reset)
        };
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(shape.title)
                .setItems(options, (dialog, which) -> {
                    if(which == 0) {
                        mPickingShape = shape;
                        mPicker.launch("image/*");
                    } else if(which == 1) showHotspot(shape);
                    else reset(shape);
                })
                .show();
    }

    private void onImagePicked(Uri uri) {
        CursorShape shape = mPickingShape;
        mPickingShape = null;
        if(uri == null || shape == null) return;
        Context context = requireContext();
        File target = file(context, shape);
        try {
            File parent = target.getParentFile();
            if(parent == null || (!parent.isDirectory() && !parent.mkdirs())) throw new IOException();
            copyImage(context, uri, target);
        } catch (IOException | SecurityException e) {
            Toast.makeText(context, R.string.cursor_image_failed, Toast.LENGTH_LONG).show();
            return;
        }
        LauncherPreferences.DEFAULT_PREF.edit().putString(shape.pathPref(), target.getAbsolutePath()).apply();
        refresh(shape);
    }

    /** Stores the picked image unchanged */
    private static void copyImage(Context context, Uri uri, File target) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, options);
        }
        if(options.outWidth <= 0) throw new IOException();
        try (InputStream in = context.getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(target)) {
            if(in == null) throw new IOException();
            byte[] buffer = new byte[8192];
            int read;
            while((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
        }
    }

    private void showHotspot(CursorShape shape) {
        View view = getLayoutInflater().inflate(R.layout.dialog_cursor_hotspot, null);
        ImageView preview = view.findViewById(R.id.hotspot_preview);
        View marker = view.findViewById(R.id.hotspot_marker);
        Slider x = view.findViewById(R.id.hotspot_x);
        Slider y = view.findViewById(R.id.hotspot_y);
        preview.setImageBitmap(CursorUtils.load(requireContext(), shape).bitmap);
        x.setValue(LauncherPreferences.DEFAULT_PREF.getInt(shape.hotXPref(), shape.hotX));
        y.setValue(LauncherPreferences.DEFAULT_PREF.getInt(shape.hotYPref(), shape.hotY));
        Runnable move = () -> {
            marker.setTranslationX(preview.getWidth() * x.getValue() / 100f - marker.getWidth() / 2f);
            marker.setTranslationY(preview.getHeight() * y.getValue() / 100f - marker.getHeight() / 2f);
        };
        x.addOnChangeListener((s, value, fromUser) -> move.run());
        y.addOnChangeListener((s, value, fromUser) -> move.run());
        preview.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> v.post(move));

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.cursor_option_hotspot)
                .setView(view)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    LauncherPreferences.DEFAULT_PREF.edit()
                            .putInt(shape.hotXPref(), (int) x.getValue())
                            .putInt(shape.hotYPref(), (int) y.getValue())
                            .apply();
                    CursorUtils.invalidate();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void reset(CursorShape shape) {
        LauncherPreferences.DEFAULT_PREF.edit()
                .remove(shape.pathPref())
                .remove(shape.hotXPref())
                .remove(shape.hotYPref())
                .apply();
        //noinspection ResultOfMethodCallIgnored
        file(requireContext(), shape).delete();
        refresh(shape);
    }

    private void refresh(CursorShape shape) {
        CursorUtils.invalidate();
        Preference preference = requirePreference("cursor_" + shape.key, Preference.class);
        boolean custom = LauncherPreferences.DEFAULT_PREF.getString(shape.pathPref(), null) != null;
        preference.setSummary(custom ? R.string.cursor_state_custom : R.string.cursor_state_default);
        int size = Math.round(32 * getResources().getDisplayMetrics().density);
        Bitmap bitmap = CursorUtils.load(requireContext(), shape).bitmap;
        float scale = (float) size / Math.max(bitmap.getWidth(), bitmap.getHeight());
        preference.setIcon(new BitmapDrawable(getResources(), Bitmap.createScaledBitmap(bitmap,
                Math.max(1, Math.round(bitmap.getWidth() * scale)),
                Math.max(1, Math.round(bitmap.getHeight() * scale)), true)));
    }

    private static File file(Context context, CursorShape shape) {
        return new File(context.getFilesDir(), "cursors/" + shape.key + ".png");
    }
}
