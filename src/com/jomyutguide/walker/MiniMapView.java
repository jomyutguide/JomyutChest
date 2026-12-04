package com.jomyutguide.walker;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import com.jomyutguide.walker.core.Pt;
import com.jomyutguide.walker.core.Walker;

import java.util.List;

/**
 * แผนที่ย่อแบบจอเรดาร์รอบจุดปัจจุบัน: จุดที่เก็บแล้ว (เขียว) จุดที่เหลือ (สีตามชนิด) ตำแหน่งล่าสุด และเส้นไปจุดถัด ๆ ไป
 * วาดเฉพาะตอนสถานะเปลี่ยน ไม่มีแอนิเมชัน
 *
 * แกนตั้ง: ค่าตั้งต้นให้ y มากอยู่ด้านบน (เทียบจากตำแหน่งสถานที่จริงในหางโจว ยังไม่ได้เทียบกับจอเกม)
 * ผู้ใช้สลับได้ในเมนูเพิ่มเติม ถ้าเทียบกับแผนที่ในเกมแล้วกลับหัว
 */
final class MiniMapView extends View {
    /** ระยะรอบจุดปัจจุบันที่แสดง (หน่วยเดียวกับพิกัดในเกม) */
    private static final int RANGE = 110;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private Walker w;
    private boolean flipY;

    MiniMapView(Context c) {
        super(c);
    }

    void set(Walker w, boolean flipY) {
        this.w = w;
        this.flipY = flipY;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas cv) {
        float W = getWidth(), H = getHeight();
        float d = getResources().getDisplayMetrics().density;
        float r = 14 * d;
        float cx = W / 2, cy = H / 2;

        cv.save();
        path.reset();
        path.addRoundRect(0, 0, W, H, r, r, Path.Direction.CW);
        cv.clipPath(path);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF0C121B);
        cv.drawRect(0, 0, W, H, p);

        // วงเรดาร์กับเส้นกากบาท
        float unit = Math.min(W, H) / 2f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1f * d);
        p.setColor(0xFF172231);
        for (int i = 1; i <= 5; i++) cv.drawCircle(cx, cy, unit * i * 0.5f, p);
        cv.drawLine(0, cy, W, cy, p);
        cv.drawLine(cx, 0, cx, H, p);

        if (w == null || w.current() == null) {
            cv.restore();
            return;
        }
        Pt cur = w.current();
        // สเกลตามด้านสั้น ให้เห็นรอบตัวเท่ากันทุกทิศ ด้านยาวได้เห็นไกลกว่า
        float scale = unit / RANGE;
        float sy = flipY ? scale : -scale;

        // เส้นไปจุดถัด ๆ ไป
        List<Integer> next = w.upcoming(4);
        p.setStrokeWidth(1.4f * d);
        p.setColor(0x80EAF2FF);
        float px = cx, py = cy;
        for (int i : next) {
            Pt q = w.at(i);
            float x = cx + (q.x - cur.x) * scale, y = cy + (q.y - cur.y) * sy;
            cv.drawLine(px, py, x, y, p);
            px = x;
            py = y;
        }

        // เส้นจากตำแหน่งล่าสุดของผู้เล่นมาจุดปัจจุบัน
        Walker.Ref ref = w.ref();
        if (ref != null) {
            float x = cx + (ref.x - cur.x) * scale, y = cy + (ref.y - cur.y) * sy;
            p.setColor(Ui.ACCENT);
            p.setStrokeWidth(2.2f * d);
            cv.drawLine(x, y, cx, cy, p);
        }

        // จุดรอบ ๆ
        float halfX = W / 2 / scale + 6, halfY = H / 2 / scale + 6;
        int n = w.size();
        for (int i = 0; i < n; i++) {
            Pt q = w.at(i);
            int dx = q.x - cur.x, dy = q.y - cur.y;
            if (dx > halfX || dx < -halfX || dy > halfY || dy < -halfY) continue;
            if (i == w.index() || !w.matches(i)) continue;
            float x = cx + dx * scale, y = cy + dy * sy;
            if (w.isDone(i)) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF1F7A50);
                cv.drawCircle(x, y, 2.8f * d, p);
            } else {
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ui.catColor(q.cat));
                cv.drawCircle(x, y, 3.4f * d, p);
            }
        }

        if (ref != null) {
            float x = cx + (ref.x - cur.x) * scale, y = cy + (ref.y - cur.y) * sy;
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.ACCENT);
            cv.drawCircle(x, y, 4.2f * d, p);
        }

        // จุดที่ดูอยู่: วงซ้อนสองชั้น เก็บแล้วเป็นสีเขียว
        int curColor = w.currentDone() ? Ui.GREEN : Ui.catColor(cur.cat);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.tint(curColor, 0x33));
        cv.drawCircle(cx, cy, 15f * d, p);
        p.setColor(curColor);
        cv.drawCircle(cx, cy, 6f * d, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2f * d);
        p.setColor(Ui.TEXT);
        cv.drawCircle(cx, cy, 10f * d, p);
        cv.restore();
    }
}
