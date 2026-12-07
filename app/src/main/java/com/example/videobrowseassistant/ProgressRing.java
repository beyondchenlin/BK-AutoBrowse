package com.example.videobrowseassistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Decorative ring. The adjacent native TextView exposes the actual progress to accessibility. */
final class ProgressRing extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private float fraction;

    ProgressRing(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setFraction(float value) {
        fraction = Math.max(0f, Math.min(1f, value));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float stroke = 9f * getResources().getDisplayMetrics().density;
        float radius = Math.min(getWidth(), getHeight()) / 2f - stroke;
        if (radius <= 0f) {
            return;
        }
        float x = getWidth() / 2f;
        float y = getHeight() / 2f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(getContext().getColor(R.color.border));
        canvas.drawCircle(x, y, radius, paint);
        paint.setColor(getContext().getColor(R.color.brand_blue));
        bounds.set(x - radius, y - radius, x + radius, y + radius);
        canvas.drawArc(bounds, -90f, fraction * 360f, false, paint);
    }
}
