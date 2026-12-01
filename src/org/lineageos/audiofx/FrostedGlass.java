/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.audiofx;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * LightningOS frosted glass. When switched on, a blurred, slowly drifting backdrop in the
 * wallpaper colours sits behind the window; big background containers become see-through and
 * cards, buttons and bars become translucent frosted panes. Works on any screen, including
 * lists as they scroll. Each app keeps its own switch.
 */
public final class FrostedGlass {
    private static final String PREFS = "lightning_glass";
    private static final String KEY = "frosted_glass";
    private static final String TAG = "frosted_glass_backdrop";
    /** How see-through panes are (0 invisible, 255 solid): over the backdrop / over content. */
    private static final int PANE_ALPHA = 105;
    private static final int PANE_ALPHA_NO_BACKDROP = 165;

    /**
     * Backgrounds already frosted. Tracked by drawable rather than by view, so a screen that
     * swaps in a new background (a list rebinding, a mode change) gets frosted again.
     */
    private static final Set<Drawable> FROSTED = Collections.newSetFromMap(new WeakHashMap<>());

    private FrostedGlass() {
    }

    public static boolean isOn(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false);
    }

    /** Saves the switch and rebuilds the screen with or without glass. */
    public static void set(Activity activity, boolean on) {
        save(activity, on);
        activity.recreate();
    }

    /** Saves the switch only (for a settings screen); see {@link #recreateIfChanged}. */
    public static void save(Context context, boolean on) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY, on).apply();
    }

    private static final java.util.Map<Activity, Boolean> APPLIED = new WeakHashMap<>();

    /** Call from onResume: rebuilds the screen if the switch changed while it was away. */
    public static boolean recreateIfChanged(Activity activity) {
        final Boolean applied = APPLIED.get(activity);
        if (applied != null && applied != isOn(activity)) {
            activity.recreate();
            return true;
        }
        return false;
    }

    /** Call at the end of onCreate (after setContentView). */
    public static void applyIfOn(Activity activity) {
        APPLIED.put(activity, isOn(activity));
        if (isOn(activity)) {
            apply(activity);
        }
    }

    private static void apply(Activity activity) {
        activity.getWindow().setStatusBarColor(Color.TRANSPARENT);
        activity.getWindow().setNavigationBarColor(Color.TRANSPARENT);
        // the whole window (not just the content area), so action bars frost too
        final ViewGroup content = (ViewGroup) activity.getWindow().getDecorView();
        if (content.findViewWithTag(TAG) != null) {
            return;
        }
        final Backdrop backdrop = new Backdrop(activity);
        backdrop.setTag(TAG);
        content.addView(backdrop, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final ViewTreeObserver.OnGlobalLayoutListener frost =
                () -> walk(content, content.getWidth(), content.getHeight());
        content.getViewTreeObserver().addOnGlobalLayoutListener(frost);
        content.post(() -> walk(content, content.getWidth(), content.getHeight()));
    }

    private static void walk(View view, int width, int height) {
        if (TAG.equals(view.getTag()) || width == 0) {
            return;
        }
        final Drawable background = view.getBackground();
        if (background != null && view.getWidth() > 0 && !FROSTED.contains(background)) {
            frost(view, width, height);
        }
        if (view instanceof ViewGroup) {
            final ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                walk(group.getChildAt(i), width, height);
            }
        }
    }

    private static void frost(View view, int width, int height) {
        final Drawable background = view.getBackground();
        if (background == null) {
            return;
        }
        if (background instanceof ColorDrawable
                && Color.alpha(((ColorDrawable) background).getColor()) == 0) {
            return;
        }
        // big screen-filling containers disappear so the backdrop shows; everything else
        // that has a fill (cards, buttons, bars, pills) becomes a frosted pane
        final boolean container = view instanceof ViewGroup
                && view.getWidth() >= width * 0.9f
                && (view.getHeight() >= height * 0.3f || background instanceof ColorDrawable);
        final Drawable frosted = background.mutate();
        frosted.setAlpha(container ? 0 : PANE_ALPHA);
        FROSTED.add(frosted);
        FROSTED.add(background);
        view.invalidate();
    }

    /** Slowly drifting colour blobs in the wallpaper colours, heavily blurred. */
    private static final class Backdrop extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int mBase;
        private final int[] mColors;
        private final float[][] mBlobs = {
                // {x, y, radius, speed x, speed y, phase} in fractions of the screen
                {0.2f, 0.2f, 0.55f, 0.07f, 0.05f, 0f},
                {0.85f, 0.35f, 0.5f, -0.05f, 0.06f, 1.3f},
                {0.3f, 0.75f, 0.6f, 0.06f, -0.04f, 2.1f},
                {0.8f, 0.9f, 0.5f, -0.04f, -0.06f, 3.7f},
        };
        private final long mStart = System.currentTimeMillis();

        Backdrop(Context context) {
            super(context);
            final boolean night = (context.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            mBase = context.getColor(night ? android.R.color.system_neutral1_900
                    : android.R.color.system_neutral1_50);
            final int shade = night ? 0 : 1;
            mColors = new int[] {
                    context.getColor(shade == 0 ? android.R.color.system_accent1_500
                            : android.R.color.system_accent1_200),
                    context.getColor(shade == 0 ? android.R.color.system_accent3_500
                            : android.R.color.system_accent3_200),
                    context.getColor(shade == 0 ? android.R.color.system_accent2_500
                            : android.R.color.system_accent2_200),
                    context.getColor(shade == 0 ? android.R.color.system_accent1_700
                            : android.R.color.system_accent1_100),
            };
            final float d = context.getResources().getDisplayMetrics().density;
            setRenderEffect(RenderEffect.createBlurEffect(60 * d, 60 * d, Shader.TileMode.CLAMP));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float time = (System.currentTimeMillis() - mStart) / 1000f;
            final int w = getWidth();
            final int h = getHeight();
            canvas.drawColor(mBase);
            for (int i = 0; i < mBlobs.length; i++) {
                final float[] b = mBlobs[i];
                final float x = w * (b[0] + 0.15f * (float) Math.sin(time * b[3] * 2 + b[5]));
                final float y = h * (b[1] + 0.12f * (float) Math.cos(time * b[4] * 2 + b[5]));
                final float r = Math.max(w, h) * b[2] * 0.6f;
                final int c = mColors[i];
                mPaint.setShader(new RadialGradient(x, y, r,
                        Color.argb(200, Color.red(c), Color.green(c), Color.blue(c)),
                        Color.argb(0, Color.red(c), Color.green(c), Color.blue(c)),
                        Shader.TileMode.CLAMP));
                canvas.drawCircle(x, y, r, mPaint);
            }
            // drift slowly; ~20 fps is plenty for something this blurred
            postInvalidateDelayed(50);
        }
    }
}
