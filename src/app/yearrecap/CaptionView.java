package app.yearrecap;

import android.content.Context;
import android.view.*;
import android.widget.*;

/** Lays a slide's text over the frame. The player, the editor and the saved video all use it, so they match. */
class CaptionView extends FrameLayout {
    final TextView text;
    private Store.Slide s = new Store.Slide();
    private float lastX, lastY;

    CaptionView(Context c) {
        super(c);
        text = new TextView(c);
        text.setGravity(Gravity.CENTER);
        int p = Math.round(16 * c.getResources().getDisplayMetrics().density);
        text.setPadding(p, p, p, p);
        addView(text, new LayoutParams(-2, -2));
    }

    void show(Store.Slide slide) {
        s = slide;
        Store.style(text, s);
        requestLayout();
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = text.getMeasuredWidth(), h = text.getMeasuredHeight();
        int x = Math.round(inside(s.x, w, r - l) * (r - l) - w / 2f), y = Math.round(inside(s.y, h, b - t) * (b - t) - h / 2f);
        text.layout(x, y, x + w, y + h);
    }

    /** Center of the text as a part (0 to 1) of the frame, kept so that the text stays fully inside. */
    static float inside(float center, float size, float frame) {
        float half = Math.min(size / 2 / frame, 0.5f);
        return Math.max(half, Math.min(1 - half, center));
    }

    /** Lets a finger anywhere on the frame drag the text. */
    void makeMovable() {
        setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                s.x = inside(inside(s.x, text.getWidth(), getWidth()) + (e.getX() - lastX) / getWidth(), text.getWidth(), getWidth());
                s.y = inside(inside(s.y, text.getHeight(), getHeight()) + (e.getY() - lastY) / getHeight(), text.getHeight(), getHeight());
                requestLayout();
            }
            lastX = e.getX();
            lastY = e.getY();
            return true;
        });
    }
}
