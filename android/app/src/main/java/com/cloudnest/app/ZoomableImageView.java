package com.cloudnest.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.ViewConfiguration;
import android.widget.ImageView;

/** Full-screen photo surface with pinch zoom and drag-to-pan. */
final class ZoomableImageView extends ImageView {
    private final Matrix matrix = new Matrix();
    private final ScaleGestureDetector scaleDetector;
    private float lastX;
    private float lastY;
    private float downX;
    private float downY;
    private float userScale = 1f;
    private final int swipeSlop;
    private OnSwipeListener onSwipeListener;
    private boolean ready;

    interface OnSwipeListener {
        void onSwipeLeft();
        void onSwipeRight();
    }

    ZoomableImageView(Context context) {
        super(context);
        setScaleType(ScaleType.MATRIX);
        swipeSlop = ViewConfiguration.get(context).getScaledTouchSlop() * 2;
        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                float target = Math.max(1f, Math.min(6f, userScale * detector.getScaleFactor()));
                float factor = target / userScale;
                matrix.postScale(factor, factor, detector.getFocusX(), detector.getFocusY());
                userScale = target;
                setImageMatrix(matrix);
                return true;
            }
        });
        setFocusable(true);
    }

    void setOnSwipeListener(OnSwipeListener listener) {
        onSwipeListener = listener;
    }

    @Override public void setImageBitmap(Bitmap bitmap) {
        super.setImageBitmap(bitmap);
        ready = false;
        post(this::fitImage);
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        fitImage();
    }

    private void fitImage() {
        Bitmap bitmap = getDrawable() instanceof android.graphics.drawable.BitmapDrawable
                ? ((android.graphics.drawable.BitmapDrawable) getDrawable()).getBitmap() : null;
        if (bitmap == null || getWidth() <= 0 || getHeight() <= 0) return;
        float fit = Math.min((float) getWidth() / bitmap.getWidth(), (float) getHeight() / bitmap.getHeight());
        float dx = (getWidth() - bitmap.getWidth() * fit) / 2f;
        float dy = (getHeight() - bitmap.getHeight() * fit) / 2f;
        matrix.reset();
        matrix.setScale(fit, fit);
        matrix.postTranslate(dx, dy);
        userScale = 1f;
        ready = true;
        setImageMatrix(matrix);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (ready) scaleDetector.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                lastX = event.getX();
                lastY = event.getY();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (ready && !scaleDetector.isInProgress() && userScale > 1f) {
                    float x = event.getX(), y = event.getY();
                    matrix.postTranslate(x - lastX, y - lastY);
                    setImageMatrix(matrix);
                    lastX = x;
                    lastY = y;
                }
                return true;
            case MotionEvent.ACTION_UP:
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (userScale <= 1.05f && Math.abs(dx) >= swipeSlop
                        && Math.abs(dx) > Math.abs(dy) * 1.25f && onSwipeListener != null) {
                    if (dx < 0) onSwipeListener.onSwipeLeft();
                    else onSwipeListener.onSwipeRight();
                    return true;
                }
                if (!ready) return true;
                performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                return true;
            default:
                return true;
        }
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }
}
