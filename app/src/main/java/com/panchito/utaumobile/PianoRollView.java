package com.panchito.utaumobile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

import com.panchito.utaumobile.core.Ust;

/** Piano roll: tocar selecciona, doble toque edita la letra, arrastrar mueve la vista. */
final class PianoRollView extends View {
    interface Listener { void editLyric(int index); }

    private static final int LOW = 24, HIGH = 107;
    private static final String[] NAMES = {"C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final float row, perTick, keys;
    private float scrollX, scrollY;
    private final GestureDetector gestures;
    private Ust ust = new Ust();
    int selected = -1;

    PianoRollView(Context context, Listener listener) {
        super(context);
        dp = getResources().getDisplayMetrics().density;
        row = 28 * dp;
        perTick = 0.18f * dp;
        keys = 44 * dp;
        scrollY = (HIGH - 72) * row;
        paint.setTextSize(13 * dp);
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                scrollX += dx;
                scrollY += dy;
                clampScroll();
                invalidate();
                return true;
            }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                selected = hit(e.getX());
                invalidate();
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                selected = hit(e.getX());
                invalidate();
                if (selected >= 0) listener.editLyric(selected);
                return true;
            }
        });
    }

    void setUst(Ust value) {
        ust = value;
        selected = -1;
        scrollX = 0;
        invalidate();
    }

    /** Las notas van seguidas, asi que basta con la posicion horizontal. */
    private int hit(float x) {
        float at = x - keys + scrollX, left = 0;
        for (int i = 0; i < ust.notes.size(); i++) {
            left += ust.notes.get(i).length() * perTick;
            if (at < left) return i;
        }
        return -1;
    }

    private void clampScroll() {
        float width = 0;
        for (Ust.Note n : ust.notes) width += n.length() * perTick;
        scrollX = Math.max(0, Math.min(scrollX, width));
        scrollY = Math.max(0, Math.min(scrollY, Math.max(0, (HIGH - LOW + 1) * row - getHeight())));
    }

    @Override public boolean onTouchEvent(MotionEvent e) { return gestures.onTouchEvent(e); }

    @Override protected void onDraw(Canvas c) {
        c.drawColor(Color.rgb(28, 28, 34));
        for (int note = HIGH; note >= LOW; note--) {
            float y = (HIGH - note) * row - scrollY;
            if (NAMES[note % 12].endsWith("#")) {
                paint.setColor(Color.rgb(22, 22, 27));
                c.drawRect(keys, y, getWidth(), y + row, paint);
            }
            paint.setColor(Color.rgb(50, 50, 58));
            c.drawLine(keys, y, getWidth(), y, paint);
        }
        float x = keys - scrollX;
        for (int i = 0; i < ust.notes.size(); i++) {
            Ust.Note n = ust.notes.get(i);
            float w = n.length() * perTick;
            if (x + w > keys && x < getWidth()) {
                float y = (HIGH - n.noteNum()) * row - scrollY;
                if (n.isRest()) {
                    if (i == selected) {
                        paint.setColor(Color.argb(50, 255, 255, 255));
                        c.drawRect(x, 0, x + w, getHeight(), paint);
                    }
                } else {
                    paint.setColor(i == selected ? Color.rgb(255, 170, 60) : Color.rgb(110, 170, 255));
                    c.drawRoundRect(x + 1, y + 2, x + w - 1, y + row - 2, 4 * dp, 4 * dp, paint);
                    paint.setColor(Color.BLACK);
                    c.drawText(n.lyric(), x + 4 * dp, y + row - 8 * dp, paint);
                }
            }
            x += w;
        }
        for (int note = HIGH; note >= LOW; note--) {
            float y = (HIGH - note) * row - scrollY;
            boolean black = NAMES[note % 12].endsWith("#");
            paint.setColor(black ? Color.rgb(60, 60, 60) : Color.WHITE);
            c.drawRect(0, y, keys, y + row - 1, paint);
            paint.setColor(black ? Color.WHITE : Color.BLACK);
            c.drawText(NAMES[note % 12] + (note / 12 - 1), 6 * dp, y + row - 8 * dp, paint);
        }
    }
}
