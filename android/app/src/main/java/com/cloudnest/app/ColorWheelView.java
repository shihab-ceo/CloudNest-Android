package com.cloudnest.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.MotionEvent;
import android.view.View;

/** Touch color wheel with full hue around the edge and lower saturation toward its center. */
final class ColorWheelView extends View {
    interface Listener { void onColorChanged(int color); }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Listener listener;
    private final int[] hues = {0xFFFF0000, 0xFFFFA000, 0xFFFFFF00, 0xFF00D060,
            0xFF00DCDC, 0xFF1680FF, 0xFF8000FF, 0xFFEC00A8, 0xFFFF0000};
    private int selectedColor;
    private float hue;
    private float saturation = 1f;
    private float centerX;
    private float centerY;
    private float radius;

    ColorWheelView(Context context, int initialColor, Listener listener) {
        super(context);
        this.listener = listener;
        selectedColor = initialColor;
        float[] hsv = new float[3];
        Color.colorToHSV(initialColor, hsv);
        hue = hsv[0];
        saturation = Math.max(.08f, hsv[1]);
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        setContentDescription("Custom accent color wheel");
    }

    int getSelectedColor() { return selectedColor; }

    void setColor(int color) {
        selectedColor = color;
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hue = hsv[0];
        saturation = Math.max(.02f, hsv[1]);
        invalidate();
        if (listener != null) listener.onColorChanged(selectedColor);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        centerX = getWidth() / 2f;
        centerY = getHeight() / 2f;
        radius = Math.max(1f, Math.min(getWidth(), getHeight()) / 2f - 13f);
        canvas.save();
        canvas.translate(centerX, centerY);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new SweepGradient(0f, 0f, hues, null));
        paint.setShadowLayer(7f, 0f, 4f, 0x66000000);
        canvas.drawCircle(0f, 0f, radius, paint);
        paint.clearShadowLayer();
        paint.setShader(null);
        paint.setShader(new RadialGradient(0f, 0f, radius,
                new int[]{Color.WHITE, Color.WHITE, 0x00FFFFFF},
                new float[]{0f, .16f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(0f, 0f, radius, paint);
        paint.setShader(null);

        double angle = Math.toRadians(hue);
        float markerRadius = radius * saturation;
        float markerX = (float) Math.cos(angle) * markerRadius;
        float markerY = (float) Math.sin(angle) * markerRadius;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3.5f);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(markerX, markerY, 8.5f, paint);
        paint.setStrokeWidth(1.5f);
        paint.setColor(0xCC102036);
        canvas.drawCircle(markerX, markerY, 8.5f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(selectedColor);
        canvas.drawCircle(markerX, markerY, 5.2f, paint);
        canvas.restore();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() != MotionEvent.ACTION_DOWN && event.getAction() != MotionEvent.ACTION_MOVE
                && event.getAction() != MotionEvent.ACTION_UP) return false;
        float dx = event.getX() - centerX;
        float dy = event.getY() - centerY;
        float distance = (float) Math.sqrt(dx * dx + dy * dy);
        saturation = Math.max(0f, Math.min(1f, distance / radius));
        hue = (float) Math.toDegrees(Math.atan2(dy, dx));
        if (hue < 0f) hue += 360f;
        selectedColor = Color.HSVToColor(new float[]{hue, saturation, 1f});
        invalidate();
        if (listener != null) listener.onColorChanged(selectedColor);
        return true;
    }
}
