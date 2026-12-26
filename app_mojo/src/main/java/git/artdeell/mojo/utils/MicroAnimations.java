package git.artdeell.mojo.utils;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.EdgeEffect;
import android.widget.ListView;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.color.MaterialColors;

import git.artdeell.mojo.R;
import git.artdeell.mojo.game.GameActivity;

/**
 * Small animations attached to views all over the launcher. They follow the choices of
 * {@link AnimationManager}: "buttons" for controls, "content" for lists and search fields.
 */
public final class MicroAnimations {
    private static final long HOLD_MS = 900;

    private MicroAnimations() {}

    /** Watches every launcher screen and dialog. The game screen is left alone. */
    public static void install(@NonNull Application application) {
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {
                if (!(activity instanceof FragmentActivity) || activity instanceof GameActivity) return;
                ((FragmentActivity) activity).getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                        new FragmentManager.FragmentLifecycleCallbacks() {
                            @Override
                            public void onFragmentStarted(@NonNull FragmentManager fm, @NonNull Fragment f) {
                                if (!(f instanceof DialogFragment)) return;
                                Dialog dialog = ((DialogFragment) f).getDialog();
                                if (dialog != null && dialog.getWindow() != null) {
                                    watch(dialog.getWindow().getDecorView());
                                }
                            }
                        }, true);
            }

            @Override
            public void onActivityStarted(@NonNull Activity activity) {
                if (!(activity instanceof GameActivity)) watch(activity.getWindow().getDecorView());
            }

            @Override public void onActivityResumed(@NonNull Activity activity) {}
            @Override public void onActivityPaused(@NonNull Activity activity) {}
            @Override public void onActivityStopped(@NonNull Activity activity) {}
            @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {}
            @Override public void onActivityDestroyed(@NonNull Activity activity) {}
        });
    }

    private static void watch(View root) {
        if (root.getTag(R.id.tag_micro_animation) != null) return;
        root.setTag(R.id.tag_micro_animation, true);
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> scan(root));
    }

    /** Attaches the animations to the views that do not have them yet */
    private static void scan(View view) {
        if (view.getTag(R.id.tag_micro_animation) == null) attach(view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) scan(group.getChildAt(i));
        }
    }

    private static void attach(View view) {
        boolean buttons = AnimationManager.isEnabled(view.getContext(), AnimationManager.TYPE_BUTTONS);
        boolean content = AnimationManager.isEnabled(view.getContext(), AnimationManager.TYPE_CONTENT);
        if (buttons && view instanceof SwitchCompat) {
            squashOnToggle((SwitchCompat) view);
        } else if (buttons && view instanceof MaterialButtonToggleGroup) {
            glide((MaterialButtonToggleGroup) view);
        } else if (content && view instanceof RecyclerView) {
            elastic((RecyclerView) view);
        } else if (content && (view instanceof ScrollView || view instanceof NestedScrollView || view instanceof ListView)) {
            // Android 12 and up stretches these by itself
            view.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        } else if (content && (view.getId() == R.id.search_mod_edittext || view.getId() == R.id.file_manager_search_pill)) {
            if (view.getWidth() == 0) return;
            unroll(view);
        } else {
            return;
        }
        view.setTag(R.id.tag_micro_animation, true);
    }

    /** Toggle squash: the switch stretches and springs back when its state changes */
    private static void squashOnToggle(SwitchCompat toggle) {
        final boolean[] checked = {toggle.isChecked()};
        final ViewTreeObserver.OnPreDrawListener listener = () -> {
            if (checked[0] != toggle.isChecked()) {
                checked[0] = toggle.isChecked();
                toggle.setScaleX(1.18f);
                toggle.setScaleY(0.84f);
                toggle.animate().scaleX(1f).scaleY(1f).setDuration(320)
                        .setInterpolator(new OvershootInterpolator(3f)).start();
            }
            return true;
        };
        toggle.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {
                checked[0] = toggle.isChecked();
                v.getViewTreeObserver().addOnPreDrawListener(listener);
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
                v.getViewTreeObserver().removeOnPreDrawListener(listener);
            }
        });
        if (toggle.isAttachedToWindow()) toggle.getViewTreeObserver().addOnPreDrawListener(listener);
    }

    /** Gliding tab: a highlight travels from the old button to the new one */
    private static void glide(MaterialButtonToggleGroup group) {
        final int[] last = {group.getCheckedButtonId()};
        group.addOnButtonCheckedListener((g, id, isChecked) -> {
            if (!isChecked || !g.isSingleSelection()) return;
            View from = g.findViewById(last[0]);
            View to = g.findViewById(id);
            last[0] = id;
            if (from == null || to == null || from == to || to.getWidth() == 0) return;
            GradientDrawable pill = new GradientDrawable();
            pill.setColor(MaterialColors.getColor(g, com.google.android.material.R.attr.colorPrimary));
            pill.setCornerRadius(to.getHeight() / 2f);
            g.getOverlay().add(pill);
            ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(320);
            animator.setInterpolator(new OvershootInterpolator(1.1f));
            animator.addUpdateListener(a -> {
                float t = (float) a.getAnimatedValue();
                int left = Math.round(from.getLeft() + (to.getLeft() - from.getLeft()) * t);
                int width = Math.round(from.getWidth() + (to.getWidth() - from.getWidth()) * t);
                pill.setBounds(left, to.getTop(), left + width, to.getBottom());
                pill.setAlpha(Math.round(110 * (1f - a.getAnimatedFraction())));
                g.invalidate();
                if (a.getAnimatedFraction() >= 1f) g.getOverlay().remove(pill);
            });
            animator.start();
        });
    }

    /** Elastic pull for lists on versions of Android that do not stretch them */
    private static void elastic(RecyclerView list) {
        list.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return;
        list.setEdgeEffectFactory(new RecyclerView.EdgeEffectFactory() {
            @NonNull
            @Override
            protected EdgeEffect createEdgeEffect(@NonNull RecyclerView view, int direction) {
                if (direction != DIRECTION_TOP && direction != DIRECTION_BOTTOM) {
                    return super.createEdgeEffect(view, direction);
                }
                final int sign = direction == DIRECTION_TOP ? 1 : -1;
                return new EdgeEffect(view.getContext()) {
                    @Override
                    public void onPull(float delta) {
                        view.animate().cancel();
                        float resistance = 1f + Math.abs(view.getTranslationY()) / 60f;
                        view.setTranslationY(view.getTranslationY() + sign * delta * view.getHeight() * 0.3f / resistance);
                    }

                    @Override
                    public void onPull(float delta, float displacement) {
                        onPull(delta);
                    }

                    @Override
                    public void onRelease() {
                        springBack();
                    }

                    @Override
                    public void onAbsorb(int velocity) {
                        view.animate().translationY(sign * Math.min(Math.abs(velocity) / 100f, 60f))
                                .setDuration(100).withEndAction(this::springBack).start();
                    }

                    private void springBack() {
                        if (view.getTranslationY() == 0f) return;
                        view.animate().translationY(0f).setDuration(380)
                                .setInterpolator(new OvershootInterpolator(2f)).start();
                    }

                    @Override
                    public boolean isFinished() {
                        return true;
                    }
                };
            }
        });
    }

    /** Search unroll: the field opens from a round button into its full width */
    private static void unroll(View field) {
        final int width = field.getWidth(), height = field.getHeight();
        final boolean rtl = field.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        ValueAnimator animator = ValueAnimator.ofInt(Math.min(height, width), width);
        animator.setDuration(420);
        animator.setInterpolator(new OvershootInterpolator(0.8f));
        animator.addUpdateListener(a -> {
            int visible = (int) a.getAnimatedValue();
            field.setClipBounds(a.getAnimatedFraction() >= 1f ? null
                    : new Rect(rtl ? width - visible : 0, 0, rtl ? width : visible, height));
        });
        animator.start();
    }

    /**
     * Hold to delete: the confirm button of an already shown dialog only acts after being held.
     * Accessibility services and keyboards still click it directly.
     */
    public static void holdToDelete(@NonNull AlertDialog dialog) {
        Button button = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (button == null || !AnimationManager.isEnabled(button.getContext(), AnimationManager.TYPE_BUTTONS)) return;
        button.setText(R.string.global_hold_to_delete);
        ColorDrawable fill = new ColorDrawable(MaterialColors.getColor(button,
                com.google.android.material.R.attr.colorError));
        fill.setAlpha(70);
        final ValueAnimator[] running = {null};
        final Runnable cancel = () -> {
            if (running[0] != null) running[0].cancel();
            running[0] = null;
            button.getOverlay().remove(fill);
        };
        final Runnable confirm = () -> {
            cancel.run();
            button.performClick();
        };
        button.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    fill.setBounds(0, 0, 0, v.getHeight());
                    v.getOverlay().add(fill);
                    running[0] = ValueAnimator.ofInt(0, v.getWidth());
                    running[0].setDuration(HOLD_MS);
                    running[0].addUpdateListener(a -> {
                        fill.setBounds(0, 0, (int) a.getAnimatedValue(), v.getHeight());
                        v.invalidate();
                    });
                    running[0].start();
                    v.postDelayed(confirm, HOLD_MS);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    v.removeCallbacks(confirm);
                    cancel.run();
                    break;
            }
            return true;
        });
    }
}
