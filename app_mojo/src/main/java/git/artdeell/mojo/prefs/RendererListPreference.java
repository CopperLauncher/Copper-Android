package git.artdeell.mojo.prefs;

import android.app.Activity;
import android.content.Context;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.preference.ListPreference;
import androidx.preference.PreferenceViewHolder;

import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;

/**
 * Renderer picker with a download button on its right side. The button opens
 * the renderers page while tapping the row itself still opens the picker.
 */
public class RendererListPreference extends ListPreference {

    public RendererListPreference(@NonNull Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
        init();
    }

    public RendererListPreference(@NonNull Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    public RendererListPreference(@NonNull Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public RendererListPreference(@NonNull Context context) {
        super(context);
        init();
    }

    private void init() {
        setWidgetLayoutResource(R.layout.preference_renderer_download_widget);
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        View downloadButton = holder.findViewById(R.id.renderer_download_button);
        if (downloadButton != null) {
            downloadButton.setOnClickListener(v -> {
                Context context = getContext();
                if (context instanceof Activity) {
                    Tools.openURL((Activity) context, "https://copper.maxjubayeryt.com/renderers");
                }
            });
        }
    }
}
