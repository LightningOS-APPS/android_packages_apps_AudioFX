/*
 * SPDX-FileCopyrightText: 2016 The CyanogenMod Project
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.audiofx.eq;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.AsyncTask;
import android.os.Vibrator;
import android.util.AttributeSet;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewPropertyAnimator;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;

import org.lineageos.audiofx.R;
import org.lineageos.audiofx.activity.EqualizerManager;
import org.lineageos.audiofx.activity.MasterConfigControl;
import org.lineageos.audiofx.activity.StateCallbacks;

import java.util.ArrayList;
import java.util.List;

public class EqContainerView extends FrameLayout
        implements StateCallbacks.EqUpdatedCallback, StateCallbacks.EqControlStateCallback {

    private static final String TAG = EqContainerView.class.getSimpleName();
    private static final boolean DEBUG = Log.isLoggable(TAG, Log.DEBUG);

    private int mWidth;
    private int mHeight;
    private MasterConfigControl mConfig;
    private EqualizerManager mEqManager;
    private List<EqBandInfo> mBandInfo;
    private List<EqBarView> mBarViews;
    private List<Integer> mSelectedBands;

    private CheckBox mLockBox;
    private ImageView mRenameControl;
    private ImageView mRemoveControl;
    private ImageView mSaveControl;
    private ViewGroup mControls;
    private boolean mControlsVisible;

    private boolean mSaveVisible;
    private boolean mRemoveVisible;
    private boolean mRenameVisible;
    private boolean mUnlockVisible;

    private int mSelectedBandColor;
    private boolean mFirstLayout = true;

    private Paint mTextPaint;
    private Paint mFreqPaint;
    private Paint mSelectedFreqPaint;
    private Paint mCenterLinePaint;
    private Path mDashPath;

    private Context mContext;
    private final Runnable mVibrateRunnable = new Runnable() {
        @Override
        public void run() {
            Vibrator v = (Vibrator) mContext.getSystemService(Context.VIBRATOR_SERVICE);
            v.vibrate(30);
        }
    };

    private int mPaddingTop;
    private int mPaddingBottom;
    private int mBarWidth;
    private int mBaseBarWidth;

    // LightningOS: smooth curve through the bar tops + touch start/end callbacks for undo
    private final android.graphics.Paint mCurvePaint =
            new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path mCurvePath = new android.graphics.Path();
    private BarInteractionListener mBarInteractionListener;

    public interface BarInteractionListener {
        void onBarTouchStart();

        void onBarTouchEnd();
    }

    public void setBarInteractionListener(BarInteractionListener l) {
        mBarInteractionListener = l;
    }
    private int mBarSeparation;
    private int mBarBottomGrabSpacePadding;

    public void stopListening() {
        for (EqBarView barView : mBarViews) {
            barView.setTag(null);
            mConfig.getCallbacks().removeEqUpdatedCallback(barView);
        }
        mConfig.getCallbacks().removeEqUpdatedCallback(this);
    }

    public void startListening() {
        for (int i = 0; i < mBandInfo.size(); i++) {

            final EqBarView eqBarView = mBarViews.get(i);
            eqBarView.setTag(mBandInfo.get(i));
            mConfig.getCallbacks().addEqUpdatedCallback(eqBarView);
        }
        mConfig.getCallbacks().addEqUpdatedCallback(this);
    }

    public static class EqBandInfo {
        public int mIndex;

        public String mFreq;
        public String mDb;
        public EqBarView mBar;
    }

    public EqContainerView(Context context) {
        super(context);
        mContext = context;
        init();
    }

    public EqContainerView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mContext = context;
        init();
    }

    public EqContainerView(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        mContext = context;
        init();
    }

    private void init() {
        setLayerType(LAYER_TYPE_HARDWARE, null);

        final Resources r = getResources();

        mBarWidth = mBaseBarWidth = r.getDimensionPixelSize(R.dimen.eq_bar_width);
        mBarSeparation = r.getDimensionPixelSize(R.dimen.separator_width);

        mBarBottomGrabSpacePadding = r.getDimensionPixelSize(R.dimen.eq_bar_bottom_grab_space);
        int freqTextSize = r.getDimensionPixelSize(R.dimen.eq_label_text_size);
        int selectedBoxTextSize = r.getDimensionPixelSize(R.dimen.eq_selected_box_height);

        int extraTopSpace = r.getDimensionPixelSize(R.dimen.eq_bar_top_padding);

        mPaddingTop = selectedBoxTextSize + extraTopSpace;
        mPaddingBottom = selectedBoxTextSize + mBarBottomGrabSpacePadding;

        mConfig = MasterConfigControl.getInstance(mContext);
        mEqManager = mConfig.getEqualizerManager();

        mBarViews = new ArrayList<>();
        mBandInfo = new ArrayList<>();
        mSelectedBands = new ArrayList<>();

        setWillNotDraw(false);

        mSelectedBandColor = r.getColor(R.color.band_bar_color_selected, mContext.getTheme());

        mTextPaint = new Paint();
        mTextPaint.setAntiAlias(true);
        mTextPaint.setColor(Color.WHITE);
        mTextPaint.setTextAlign(Paint.Align.CENTER);
        mTextPaint.setElegantTextHeight(true);
        mTextPaint.setTextSize(selectedBoxTextSize);

        mFreqPaint = new Paint();
        mFreqPaint.setAntiAlias(true);
        mFreqPaint.setColor(Color.WHITE);
        mFreqPaint.setTextAlign(Paint.Align.CENTER);
        mFreqPaint.setTextSize(freqTextSize);

        mSelectedFreqPaint = new Paint(mFreqPaint);
        mSelectedFreqPaint.setAntiAlias(true);
        mSelectedFreqPaint.setTextSize(selectedBoxTextSize);

        mCenterLinePaint = new Paint();
        mCenterLinePaint.setColor(Color.WHITE);
        mCenterLinePaint.setAntiAlias(true);
        mCenterLinePaint.setPathEffect(new DashPathEffect(new float[]{6, 6}, 0));
        mCenterLinePaint.setStyle(Paint.Style.STROKE);
        mCenterLinePaint.setAntiAlias(true);

        getViewTreeObserver().addOnGlobalLayoutListener(this::generateAndAddBars);
    }

    @Override
    public boolean hasOverlappingRendering() {
        return true;
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();

        mControls = findViewById(R.id.eq_controls);

        mLockBox = findViewById(R.id.lock);
        mLockBox.setOnCheckedChangeListener(mEqManager.getLockChangeListener());

        mRenameControl = findViewById(R.id.rename);
        mRemoveControl = findViewById(R.id.remove);
        mSaveControl = findViewById(R.id.save);
    }

    @Override
    protected void onAttachedToWindow() {
        if (DEBUG) Log.d(TAG, "onAttachedToWindow()");
        super.onAttachedToWindow();

        mConfig.getCallbacks().addEqControlStateCallback(this);
        onPresetChanged(mEqManager.getCurrentPresetIndex()); // update initial state
    }

    @Override
    protected void onDetachedFromWindow() {
        if (DEBUG) Log.d(TAG, "onDetachedFromWindow()");
        mConfig.getCallbacks().removeEqControlStateCallback(this);
        super.onDetachedFromWindow();
    }

    @Override
    public boolean shouldDelayChildPressedState() {
        return false;
    }

    private void generateAndAddBars() {
        if (mFirstLayout) {
            mFirstLayout = false;
            mBarViews.clear();

            for (int i = 0; i < mEqManager.getNumBands(); i++) {
                final EqBandInfo band = new EqBandInfo();
                band.mIndex = i;
                mBandInfo.add(band);

                final EqBarView bar = new EqBarView(mContext);
                band.mBar = bar;
                bar.setTag(band);
                bar.setOnTouchListener((v, event) -> {
                    if (mEqManager.isEqualizerLocked()) {
                        return false;
                    }
                    switch (event.getActionMasked()) {

                        case MotionEvent.ACTION_DOWN:
                            startBarInteraction(bar);
                            break;
                        case MotionEvent.ACTION_CANCEL:
                        case MotionEvent.ACTION_UP:
                            stopBarInteraction(bar);
                            break;
                    }

                    return false;
                });

                // set correct initial alpha
                if (i % 2 == 0) {
                    bar.setAlpha(0.6f);
                } else {
                    bar.setAlpha(0.8f);
                }
                bar.setBackgroundColor(Color.WHITE);
                // LightningOS: pill bars
                bar.setOutlineProvider(new android.view.ViewOutlineProvider() {
                    @Override
                    public void getOutline(android.view.View v, android.graphics.Outline o) {
                        o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getWidth() / 2f);
                    }
                });
                bar.setClipToOutline(true);

                bar.setNormalWidth(mBarWidth);
                addView(bar, getFrameParams(i));
                bar.setParentHeight(mHeight, getTop());

                final float freq = mEqManager.getCenterFreq(i);
                band.mFreq = String.format(freq < 1000 ? "%.0f" : "%.0fk",
                        freq < 1000 ? freq : freq / 1000);;
                mBarViews.add(bar);
            }
            updateSelectedBands();
        } else {
            for (EqBarView barView : mBarViews) {
                barView.setParentHeight(mHeight, getTop());
            }
        }
    }

    public EqBarView startTouchingBarUnder(MotionEvent event) {
        // LightningOS: the event comes from the parent, so convert into our coordinates
        EqBarView foundBar = findBar(event.getX() - getLeft(), event.getY() - getTop(),
                mBarViews);
        if (foundBar != null) {
            foundBar.updateHeight();

            foundBar.startInteraction(event.getRawX(), event.getRawY());
            startBarInteraction(foundBar);
        }
        return foundBar;
    }

    public void startBarInteraction(EqBarView bar) {
        if (mBarInteractionListener != null) {
            mBarInteractionListener.onBarTouchStart();
        }
        setControlsVisible(false, false);
        EqBandInfo band = (EqBandInfo) bar.getTag();
        mSelectedBands.add(band.mIndex);
        updateSelectedBands();
        AsyncTask.execute(mVibrateRunnable);
    }

    public void stopBarInteraction(EqBarView bar) {
        EqBandInfo band = (EqBandInfo) bar.getTag();
        mSelectedBands.remove((Integer) band.mIndex);
        updateSelectedBands();
        setControlsVisible(mControlsVisible, true);
        if (mBarInteractionListener != null) {
            mBarInteractionListener.onBarTouchEnd();
        }
    }

    private EqBarView findBar(float x, float y, List<EqBarView> targets) {
        final int count = targets.size();
        for (int i = 0; i < count; i++) {
            final EqBarView target = targets.get(i);
            if (target.getRight() > x && target.getTop() < y
                    && target.getBottom() > y && target.getLeft() < x) {
                return target;
            }
        }
        return null;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        mWidth = w;
        mHeight = h - mPaddingTop - mPaddingBottom;
        // LightningOS: spread bars across the card so they're easy to grab
        if (mEqManager != null && mEqManager.getNumBands() > 1) {
            final int n = mEqManager.getNumBands();
            final int minGap = Math.round(8 * getResources().getDisplayMetrics().density);
            final int usable = Math.round(w * 0.86f);
            // narrower bars when there are many bands (10-band mode)
            mBarWidth = Math.min(mBaseBarWidth,
                    Math.max(Math.round(10 * getResources().getDisplayMetrics().density),
                            (usable - (n - 1) * minGap) / n));
            mBarSeparation = Math.max(minGap, (usable - n * mBarWidth) / (n - 1));
        }
        generateAndAddBars();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        //---------------------------------------------------

        if (mFirstLayout) {
            return;
        }

        int dashY = bottom - mPaddingBottom - (mHeight / 2);

        final int widthOfBars = (mEqManager.getNumBands() * mBarWidth)
                + ((mEqManager.getNumBands() - 1) * mBarSeparation);
        final int freeSpace = mWidth - widthOfBars;

        int mCurLeft = (freeSpace / 2);
        final int childCount = getChildCount();
        for (int i = 0; i < childCount; i++) {
            final View child = getChildAt(i);

            if (child instanceof EqBarView) {
                final int childWidth = child.getMeasuredWidth();
                final int childHeight = child.getMeasuredHeight();

                int l = mCurLeft;
                int r = l + mBarWidth;

                mCurLeft += mBarWidth + mBarSeparation;

                if (((EqBarView) child).isUserInteracting()) {
                    l -= childWidth / 4;
                    r += childWidth / 4;
                }

                final int layoutTop = top + mHeight - childHeight + mPaddingTop;
                final int layoutBottom = layoutTop + childHeight
                        + mPaddingBottom - (mPaddingBottom - mBarBottomGrabSpacePadding);
                child.layout(l, layoutTop, r, layoutBottom);
            }
        }

        // LightningOS: live spectrum fills the bar area behind the bars
        final View spectrum = findViewById(R.id.spectrum);
        if (spectrum != null) {
            spectrum.layout(0, mPaddingTop, mWidth,
                    getHeight() - mPaddingBottom + mBarBottomGrabSpacePadding);
        }

        if (changed || mDashPath == null) {
            mDashPath = new Path();
            mDashPath.reset();
            mDashPath.moveTo(freeSpace / 2f, dashY);
            mDashPath.lineTo(widthOfBars + (freeSpace / 2f), dashY);
        }

        mControls.layout(
                right - mControls.getMeasuredWidth() - mControls.getPaddingLeft(),
                top + mControls.getPaddingTop(),
                right - mControls.getPaddingRight(),
                top + mControls.getMeasuredHeight() + mControls.getPaddingTop()
                        + mControls.getPaddingBottom()
        );
    }


    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
        // LightningOS: Catmull-Rom curve through the rounded bar tops
        final int n = mBarViews.size();
        if (n < 2) {
            return;
        }
        final float[] xs = new float[n];
        final float[] ys = new float[n];
        for (int i = 0; i < n; i++) {
            final EqBarView b = mBarViews.get(i);
            xs[i] = b.getX() + b.getWidth() / 2f;
            ys[i] = b.getY() + b.getWidth() / 2f;
        }
        mCurvePath.reset();
        mCurvePath.moveTo(xs[0], ys[0]);
        for (int i = 0; i < n - 1; i++) {
            final int p = Math.max(0, i - 1);
            final int q = Math.min(n - 1, i + 2);
            mCurvePath.cubicTo(
                    xs[i] + (xs[i + 1] - xs[p]) / 6f, ys[i] + (ys[i + 1] - ys[p]) / 6f,
                    xs[i + 1] - (xs[q] - xs[i]) / 6f, ys[i + 1] - (ys[q] - ys[i]) / 6f,
                    xs[i + 1], ys[i + 1]);
        }
        if (mCurvePaint.getStrokeWidth() == 0f) {
            mCurvePaint.setStyle(android.graphics.Paint.Style.STROKE);
            mCurvePaint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            mCurvePaint.setStrokeWidth(2.5f * getResources().getDisplayMetrics().density);
            mCurvePaint.setColor(0xB3FFFFFF);
        }
        canvas.drawPath(mCurvePath, mCurvePaint);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);

        canvas.drawPath(mDashPath, mCenterLinePaint);

        for (int i = 0; i < mBandInfo.size(); i++) {
            EqBandInfo info = mBandInfo.get(i);

            final float x = info.mBar.getX() + (info.mBar.getWidth() / 2f);
            final boolean userInteracting = info.mBar.isUserInteracting();
            if (userInteracting) {
                canvas.drawText(
                        info.mDb,
                        x,
                        info.mBar.getY() - (mTextPaint.getTextSize() / 2),
                        mTextPaint);
            }

            Paint drawPaint = userInteracting ? mSelectedFreqPaint : mFreqPaint;

            canvas.drawText(info.mFreq, x,
                    info.mBar.getBottom() + drawPaint.getTextSize(),
                    drawPaint);
        }
    }

    private void updateSelectedBands() {
        for (int i = 0; i < mEqManager.getNumBands(); i++) {
            EqBandInfo tag = mBandInfo.get(i);
            final EqBarView bar = findViewWithTag(tag);
            if (bar != null) {
                final ViewPropertyAnimator barAnimation = bar.animate().withLayer();
                if (mSelectedBands.isEmpty()) {
                    if (i % 2 == 0) {
                        barAnimation.alpha(0.6f);
                    } else {
                        barAnimation.alpha(0.8f);
                    }
                } else if (mSelectedBands.contains(i)) {
                    barAnimation.alpha(1f);
                    bar.setBackgroundColor(mSelectedBandColor);
                } else {
                    barAnimation.alpha(0.40f);
                }
            }
        }
    }

    private FrameLayout.LayoutParams getFrameParams(int index) {
        int width = mBarWidth;
        int height = Math.round((1 - mEqManager.projectY(mEqManager.getLevel(index))) * mHeight);
        FrameLayout.LayoutParams ll = new FrameLayout.LayoutParams(width, height);
        ll.gravity = Gravity.TOP;
        return ll;
    }

    @Override
    public void onBandLevelChange(int band, float dB, boolean fromSystem) {
        if (mFirstLayout) return;
        // LightningOS: the band count can change (10-band switch) before the bars rebuild
        if (band < 0 || band >= mBandInfo.size()) return;
        mBandInfo.get(band).mDb = dB != 0 ? String.format("%+1.1f", dB) : "0.0";
        invalidate();
    }

    @Override
    public void onPresetChanged(int newPresetIndex) {
        updateEqState();
        if (mEqManager.isUserPreset()) {
            mLockBox.setChecked(mEqManager.isEqualizerLocked());
        }
    }

    @Override
    public void updateEqState(boolean saveVisible, boolean removeVisible,
            boolean renameVisible, boolean unlockVisible) {
        mControlsVisible = mEqManager.isUserPreset() || mEqManager.isCustomPreset();
        mSaveVisible = saveVisible;
        mRemoveVisible = removeVisible;
        mRenameVisible = renameVisible;
        mUnlockVisible = unlockVisible;
        updateEqState();
    }

    public void updateEqState() {
        setControlsVisible(mControlsVisible && mSelectedBands.isEmpty(), false);

        animateControl(mLockBox, mUnlockVisible);
        animateControl(mRemoveControl, mRemoveVisible);
        animateControl(mRenameControl, mRenameVisible);
        animateControl(mSaveControl, mSaveVisible);
    }

    private void animateControl(final View v, boolean visible) {
        if (visible) {
            v.setVisibility(View.VISIBLE);
            v.animate()
                    .alpha(1f)
                    .setDuration(350)
                    .withEndAction(null);
        } else {
            v.animate()
                    .alpha(0f)
                    .setDuration(350)
                    .withEndAction(() -> v.setVisibility(View.INVISIBLE));
        }
    }

    @Override
    public void onPresetsChanged() {
    }

    public void setControlsVisible(boolean visible, boolean keepChange) {
        if (keepChange) {
            mControlsVisible = visible;
        }

        if (mControls != null) {
            animateControl(mControls, visible);
        }
    }

}
