package com.cloudnest.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

/** Small shaded, colorful navigation illustrations matching CloudNest's gallery theme. */
final class RealisticNavIcon extends View {
    private final String kind;
    private final int accent;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    RealisticNavIcon(Context context, String kind, int accent) {
        super(context);
        this.kind = kind;
        this.accent = accent;
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        setContentDescription(kind);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float scale = Math.min(getWidth(), getHeight()) / 48f;
        canvas.save();
        canvas.translate((getWidth() - 48f * scale) / 2f, (getHeight() - 48f * scale) / 2f);
        canvas.scale(scale, scale);
        if ("photos".equals(kind)) drawFlower(canvas);
        else if ("drive".equals(kind)) drawFolder(canvas);
        else if ("shared".equals(kind)) drawShare(canvas);
        else if ("messages".equals(kind)) drawMessages(canvas);
        else if ("backup".equals(kind)) drawBackup(canvas);
        else drawGear(canvas);
        canvas.restore();
    }

    private void drawFlower(Canvas canvas) {
        int[] colors = {0xFFFF4B62, 0xFFFFA326, 0xFFFFD534, 0xFF36C98A, 0xFF28B8EA, 0xFF6878F5};
        RectF petal = new RectF(20.4f, 5.2f, 27.6f, 25.4f);
        for (int i = 0; i < 6; i++) {
            canvas.save();
            canvas.rotate(i * 60f, 24f, 24f);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(21f, 6f, 27f, 25f,
                    brighten(colors[i], 32), colors[i], Shader.TileMode.CLAMP));
            paint.setShadowLayer(1.7f, 0.5f, 1.7f, 0x66000000);
            canvas.drawRoundRect(petal, 4.2f, 4.2f, paint);
            paint.clearShadowLayer();
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.8f);
            paint.setColor(0x55FFFFFF);
            canvas.drawLine(22f, 8f, 23f, 15f, paint);
            canvas.restore();
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(22.5f, 21.5f, 5f,
                new int[]{0xFFFFF7D2, 0xFFFFB32D, 0xFFE66C25}, null, Shader.TileMode.CLAMP));
        canvas.drawCircle(24f, 24f, 4.3f, paint);
        paint.setShader(null);
        paint.setColor(0x99FFFFFF);
        canvas.drawCircle(22.5f, 22.3f, 1.1f, paint);
        paint.setColor(Color.WHITE);
    }

    private void drawFolder(Canvas canvas) {
        Path back = new Path();
        back.moveTo(5f, 12f); back.lineTo(19f, 12f); back.lineTo(23f, 16f);
        back.lineTo(42f, 16f); back.lineTo(42f, 37f); back.quadTo(42f, 40f, 39f, 40f);
        back.lineTo(8f, 40f); back.quadTo(5f, 40f, 5f, 37f); back.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(8f, 12f, 38f, 40f,
                new int[]{0xFFFFE788, 0xFFFFA434, 0xFFE98753}, null, Shader.TileMode.CLAMP));
        paint.setShadowLayer(2.2f, 0f, 2.4f, 0x77000000);
        canvas.drawPath(back, paint);
        paint.clearShadowLayer();

        RectF sheet = new RectF(18f, 9f, 35f, 32f);
        paint.setShader(new LinearGradient(19f, 10f, 33f, 31f,
                new int[]{0xFFFFFFFF, 0xFFE6F1FF}, null, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(sheet, 3f, 3f, paint);
        paint.setShader(null);
        paint.setColor(0xFF8FA7C5);
        paint.setStrokeWidth(1.2f);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawLine(22f, 16f, 31f, 16f, paint);
        canvas.drawLine(22f, 20f, 30f, 20f, paint);
        canvas.drawLine(22f, 24f, 29f, 24f, paint);

        Path front = new Path();
        front.moveTo(5f, 20f); front.quadTo(5f, 17f, 8f, 17f); front.lineTo(40f, 17f);
        front.quadTo(43f, 17f, 42f, 20f); front.lineTo(39f, 37f);
        front.quadTo(38.5f, 40f, 35f, 40f); front.lineTo(8f, 40f);
        front.quadTo(5f, 40f, 5f, 37f); front.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(8f, 17f, 37f, 40f,
                new int[]{0xFFFFC54F, 0xFFFF8A38, 0xFFE35183}, null, Shader.TileMode.CLAMP));
        canvas.drawPath(front, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.3f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0x99FFF0B1);
        canvas.drawLine(9f, 20f, 37f, 20f, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawShare(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4.5f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setShader(new LinearGradient(13f, 13f, 36f, 36f,
                new int[]{0xFF6BD8FF, 0xFF2197F3, 0xFF2866D9}, null, Shader.TileMode.CLAMP));
        paint.setShadowLayer(1.8f, 0f, 1.8f, 0x77000000);
        canvas.drawLine(14.5f, 24f, 33f, 13.5f, paint);
        canvas.drawLine(14.5f, 24f, 33f, 34.5f, paint);
        paint.clearShadowLayer();
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        drawShareNode(canvas, 13f, 24f, 6.2f, 0xFF61D8FF, 0xFF1678E7);
        drawShareNode(canvas, 35f, 12f, 6.2f, 0xFF9BEAFF, 0xFF2388E8);
        drawShareNode(canvas, 35f, 36f, 6.2f, 0xFF67D3FF, 0xFF165BCC);
    }

    private void drawMessages(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(7f, 8f, 38f, 37f,
                new int[]{0xFF9BEAFF, 0xFF35BCEB, 0xFF1673D6}, null, Shader.TileMode.CLAMP));
        paint.setShadowLayer(2.1f, 0f, 2f, 0x88000000);
        RectF bubble = new RectF(5f, 7f, 39f, 31f);
        canvas.drawRoundRect(bubble, 9f, 9f, paint);
        Path tail = new Path();
        tail.moveTo(12f, 28f); tail.lineTo(8f, 39f); tail.lineTo(23f, 29f); tail.close();
        canvas.drawPath(tail, paint);
        paint.clearShadowLayer();
        paint.setShader(null);
        paint.setColor(0xAAFFFFFF);
        paint.setStrokeWidth(2.3f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawLine(12f, 15f, 31f, 15f, paint);
        canvas.drawLine(12f, 21f, 27f, 21f, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawShareNode(Canvas canvas, float x, float y, float radius, int light, int dark) {
        paint.setShader(new RadialGradient(x - radius * .3f, y - radius * .4f, radius * 1.7f,
                new int[]{0xFFFFFFFF, light, dark}, new float[]{0f, .38f, 1f}, Shader.TileMode.CLAMP));
        paint.setShadowLayer(2f, 0f, 1.5f, 0x77000000);
        canvas.drawCircle(x, y, radius, paint);
        paint.clearShadowLayer();
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.8f);
        paint.setColor(0xAAFFFFFF);
        canvas.drawCircle(x, y, radius - .5f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xCCFFFFFF);
        canvas.drawCircle(x - 1.7f, y - 2.1f, 1.5f, paint);
    }

    private void drawBackup(Canvas canvas) {
        android.graphics.drawable.Drawable icon = getContext().getDrawable(R.mipmap.ic_launcher);
        if (icon == null) {
            paint.setShader(new RadialGradient(24f, 19f, 23f,
                    new int[]{brighten(accent, 80), accent, darken(accent, 45)}, null, Shader.TileMode.CLAMP));
            canvas.drawCircle(24f, 24f, 19f, paint);
            paint.setShader(null);
            paint.setColor(Color.WHITE);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(21f);
            canvas.drawText("☁", 24f, 31f, paint);
            return;
        }
        Rect bounds = new Rect(1, 1, 47, 47);
        icon.setBounds(bounds);
        icon.draw(canvas);
    }

    private void drawGear(Canvas canvas) {
        Path gear = new Path();
        gear.setFillType(Path.FillType.EVEN_ODD);
        for (int i = 0; i < 48; i++) {
            double angle = Math.toRadians(-90 + i * 7.5);
            int phase = i % 4;
            float radius = (phase == 1 || phase == 2) ? 18f : 14.2f;
            float x = 24f + (float) Math.cos(angle) * radius;
            float y = 24f + (float) Math.sin(angle) * radius;
            if (i == 0) gear.moveTo(x, y); else gear.lineTo(x, y);
        }
        gear.close();
        gear.addCircle(24f, 24f, 8.4f, Path.Direction.CW);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(18f, 14f, 31f,
                new int[]{0xFFFFFFFF, 0xFFB9C6D8, 0xFF65738A, 0xFF3A465A},
                new float[]{0f, .4f, .77f, 1f}, Shader.TileMode.CLAMP));
        paint.setShadowLayer(2f, 0f, 2f, 0x99000000);
        canvas.drawPath(gear, paint);
        paint.clearShadowLayer();
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.8f);
        paint.setColor(0x99FFFFFF);
        canvas.drawCircle(24f, 24f, 16.2f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(21f, 20f, 9f,
                new int[]{0xFFF7FBFF, 0xFF8190A7, 0xFF37465D}, null, Shader.TileMode.CLAMP));
        canvas.drawCircle(24f, 24f, 7.7f, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f);
        paint.setColor(0xAFFFFFFF);
        canvas.drawArc(new RectF(16f, 16f, 31f, 31f), 205f, 95f, false, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private int brighten(int color, int amount) {
        return Color.rgb(Math.min(255, Color.red(color) + amount), Math.min(255, Color.green(color) + amount), Math.min(255, Color.blue(color) + amount));
    }

    private int darken(int color, int amount) {
        return Color.rgb(Math.max(0, Color.red(color) - amount), Math.max(0, Color.green(color) - amount), Math.max(0, Color.blue(color) - amount));
    }
}
