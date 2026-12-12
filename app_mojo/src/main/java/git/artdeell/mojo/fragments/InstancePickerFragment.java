package git.artdeell.mojo.fragments;

import android.os.Bundle;
import android.view.View;
import android.widget.ListView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.fragment.app.Fragment;

import java.io.IOException;

import git.artdeell.mojo.MojoApplication;
import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.extra.ExtraConstants;
import git.artdeell.mojo.extra.ExtraCore;
import git.artdeell.mojo.instances.DisplayInstance;
import git.artdeell.mojo.instances.InstanceAdapter;
import git.artdeell.mojo.instances.InstanceAdapterExtra;
import git.artdeell.mojo.instances.Instances;
import git.artdeell.mojo.utils.AnimationManager;
import git.artdeell.mojo.utils.BackRow;

/**
 * The list of the instance spinner as a screen. The landscape layout opens it in the right pane
 * instead of the popup of the spinner, which would have to fit in the thin bar.
 */
public class InstancePickerFragment extends Fragment {
    public static final String TAG = "InstancePickerFragment";
    private static final int EXTRA_CREATE = 0;

    private InstanceAdapter mAdapter;

    public InstancePickerFragment() {
        super(R.layout.fragment_instance_picker);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        BackRow.bind(view);

        mAdapter = new InstanceAdapter(new InstanceAdapterExtra[]{
                new InstanceAdapterExtra(EXTRA_CREATE, R.string.create_instance,
                        ResourcesCompat.getDrawable(getResources(), R.drawable.ic_add, view.getContext().getTheme()))
        });
        ListView list = view.findViewById(R.id.instance_picker_list);
        list.setAdapter(mAdapter);
        AnimationManager.applyListAnimation(list);
        list.setOnItemClickListener((parent, itemView, position, id) -> {
            Object item = mAdapter.getItem(position);
            if (item instanceof DisplayInstance) {
                Instances.setSelectedInstance((DisplayInstance) item);
                ExtraCore.setValue(ExtraConstants.REFRESH_VERSION_SPINNER, true);
                Tools.goBack(requireActivity());
            } else if (item instanceof InstanceAdapterExtra) {
                Tools.swapFragment(requireActivity(), ProfileTypeSelectFragment.class,
                        ProfileTypeSelectFragment.TAG, null);
            }
        });

        MojoApplication.sExecutorService.execute(() -> {
            try {
                final Instances instances = Instances.loadDisplay();
                Tools.runOnUiThread(() -> {
                    if (!isAdded()) return;
                    mAdapter.applyInstances(instances);
                    list.setSelection(instances.selectedIndex);
                });
            } catch (final IOException e) {
                Tools.runOnUiThread(() -> {
                    if (isAdded()) Tools.showError(requireContext(), e);
                });
            }
        });
    }
}
