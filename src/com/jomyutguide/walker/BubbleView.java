package com.jomyutguide.walker;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

import com.jomyutguide.walker.core.Pt;

/**
 * ปุ่มกลมลอย: โชว์พิกัดจุด (x, y, ความสูง) กรอบเป็นสีของชนิดจุด เก็บแล้ว = กรอบเขียวกับเครื่องหมายถูก
 * มีป้ายกลมเล็กที่ขอบซ้ายบนบอกชนิดจุด (หีบ ปริศนา มอนสเตอร์ ของสะสม)
 * กับป้ายเครื่องหมาย ? ที่ขอบขวาบน เมื่อจุดนั้นมีรายละเอียดให้อ่านเพิ่ม (วิธีทำ ต้องทำอะไรก่อน ภาพประกอบ) แตะที่ป้ายนี้ = เปิดหน้าต่างรายละเอียด
 *
 * ระหว่างกดค้าง มีเส้นวิ่งรอบวง: กำลังจะติ๊กเก็บ = เส้นเขียววิ่งทับกรอบ · กำลังจะเอาติ๊กออก = เส้นสีเดิมของจุดวิ่งทับกรอบเขียว
 * กดค้างเก็บสำเร็จ = เครื่องหมายถูกใหญ่วาดขึ้นกลางวง แล้วเลื่อนออกทางซ้าย พิกัดจุดถัดไปเลื่อนเข้าจากทางขวา
 * ช่องล็อก (จุดที่เหลือบัญชีนี้ยังไม่เห็น) = รูปหีบสีเทาติดแม่กุญแจ วาดเองด้วยเส้น ไม่ใช้ไฟล์ภาพ
 *
 * เบาเครื่อง (เจ้าของสั่ง 4 ธ.ค. 2026 ให้คำนึงถึง performance):
 *  - วาดใหม่เฉพาะตอนค่าที่แสดงเปลี่ยน ระหว่างกดค้าง (ผู้เรียกขยับ hold) กับระหว่างแอนิเมชันสั้น ๆ ของตัวเองเท่านั้น
 *  - ไม่สร้างของใหม่ระหว่างวาด: ไอคอนของแต่ละชนิดสร้างครั้งเดียว ขนาดตัวหนังสือคิดครั้งเดียว
 *  - แอนิเมชันคิดจากนาฬิกาของเครื่อง (ไม่ใช้ ValueAnimator ซึ่งถูกคูณด้วยค่าความเร็วแอนิเมชันของระบบ) เฟรมตกก็จบตรงเวลา
 */
final class BubbleView extends View {
    private static final int NUM = 0, MSG = 1, LOCK = 2, CHECK = 3;
    /** เวลาที่เครื่องหมายถูกใช้วาดตัวเองขึ้นมา */
    private static final long CHECK_IN_MS = 170;
    /** เวลาเลื่อนจากเครื่องหมายถูกไปของถัดไป */
    private static final long SLIDE_MS = 230;
    /**
     * ระยะจากขอบของปุ่มถึงเส้นวง (dp) กับตำแหน่งจุดกลางของป้ายเล็ก (เท่าของรัศมีวง วัดตามแนวนอนและแนวตั้งจากจุดกลาง)
     * เจ้าของทัก 4 ธ.ค. 2026 "มันบังพิกัดไปหน่อย ปรับหน่อย อาจจะขยายวงอีกหน่อยก็ได้": ป้ายชนิดจุดกับป้าย ? เดิมอยู่ในวง ทับหลักแรกกับหลักท้ายของเลขบรรทัดบน
     * ตอนนี้ปุ่มใหญ่ขึ้น (66 เป็น 80dp) วงรัศมี 34dp ป้ายย้ายออกไปเกาะบนเส้นวงที่มุม (จุดกลางป้ายอยู่นอกวง) เลข 4 หลักห่างจากป้ายราว 2dp
     * จะแก้ขนาดตัวเลขหรือป้าย ต้องคิดระยะนี้ใหม่: มุมบนของเลขบรรทัดแรกต้องห่างจุดกลางป้ายเกินรัศมีป้าย (9.5dp)
     */
    private static final float INSET_DP = 6f;
    private static final float BADGE_AT = 0.82f;

    /** สิ่งที่โชว์กลางวงหนึ่งหน้า */
    private static final class Face {
        int kind = MSG;
        String x = "", y = "", z = "";
        String msg = "";
        int color = Ui.ACCENT;
        boolean collected;
        /** จุดนี้มีรายละเอียดให้อ่านเพิ่ม = โชว์ป้าย ? ที่ขอบขวาบน */
        boolean help;
        int cat = -1;

        void copy(Face o) {
            kind = o.kind;
            x = o.x;
            y = o.y;
            z = o.z;
            msg = o.msg;
            color = o.color;
            collected = o.collected;
            help = o.help;
            cat = o.cat;
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final RectF box = new RectF();
    private final Path path = new Path();
    private final Path part = new Path();
    private final Path clip = new Path();
    private final PathMeasure measure = new PathMeasure();
    private final Drawable[] icons = new Drawable[4];
    private final Face cur = new Face();
    /** หน้าก่อนหน้า ใช้ระหว่างเลื่อนเท่านั้น */
    private final Face old = new Face();
    private long slideStart;
    private long checkStart;
    private float hold;
    private final float d;
    private final float spBig, spSmall, spMsg, spHelp;

    BubbleView(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        spBig = Ui.sp(c, 16);
        spSmall = Ui.sp(c, 12);
        spMsg = Ui.sp(c, 14);
        spHelp = Ui.sp(c, 13);
        paint.setFontFeatureSettings("tnum");
    }

    /** เริ่มเลื่อนถ้าหน้าที่โชว์อยู่คือเครื่องหมายถูก (เพิ่งกดค้างเก็บสำเร็จ) ไม่งั้นเปลี่ยนทันที */
    private void begin() {
        if (cur.kind == CHECK && getWidth() > 0) {
            old.copy(cur);
            slideStart = SystemClock.uptimeMillis();
        } else {
            slideStart = 0;
        }
    }

    /** โชว์จุดนี้ collected = จุดนี้ติ๊กเก็บแล้ว (กรอบเขียว) */
    void show(Pt p, boolean collected) {
        begin();
        cur.kind = NUM;
        cur.x = String.valueOf(p.x);
        cur.y = String.valueOf(p.y);
        cur.z = p.hasZ ? String.valueOf(p.z) : "";
        cur.color = Ui.catColor(p.cat);
        cur.collected = collected;
        cur.help = p.more;
        cur.cat = p.cat;
        invalidate();
    }

    /** ไม่มีจุดให้โชว์ (เก็บครบ หรือไม่มีจุดชนิดนี้) */
    void showMessage(String message) {
        begin();
        cur.kind = MSG;
        cur.msg = message;
        cur.color = Ui.GREEN;
        cur.collected = false;
        cur.help = false;
        cur.cat = -1;
        invalidate();
    }

    /** ช่องล็อก: หีบสีเทาติดแม่กุญแจ */
    void showLocked() {
        begin();
        cur.kind = LOCK;
        cur.color = Ui.LOCK;
        cur.collected = false;
        cur.help = false;
        cur.cat = -1;
        invalidate();
    }

    /**
     * กดค้างเก็บสำเร็จ: เครื่องหมายถูกใหญ่วาดขึ้นกลางวง กรอบเขียว ผู้เรียกจะสั่งโชว์จุดถัดไปเองหลังครู่หนึ่ง (แล้วจะเลื่อนเข้ามาแทน)
     * เจ้าของสั่ง 4 ธ.ค. 2026: "อยากให้ขึ้นเครื่องหมายถูกกลางจอวงกลมด้วยแป๊บนึง ประมาณ 0.4 วิ ค่อยแสดงพิกัดถัดไป"
     * กับ "เล่น animation slide ได้ก็ดีนะ จะได้ดู smooth และ smart"
     */
    void showCheck() {
        if (cur.kind == CHECK) return; // โชว์อยู่แล้ว ไม่เริ่มวาดใหม่
        slideStart = 0;
        cur.kind = CHECK;
        cur.color = Ui.GREEN;
        cur.collected = true;
        cur.help = false;
        cur.cat = -1;
        checkStart = SystemClock.uptimeMillis();
        invalidate();
    }

    /** ความคืบหน้าของการกดค้าง 0 ถึง 1 */
    void setHold(float f) {
        if (f != hold) {
            hold = f;
            invalidate();
        }
    }

    /**
     * ตำแหน่ง (ในพิกัดของปุ่มกลม) อยู่บนป้าย ? ไหม ใช้ตัดสินว่าการแตะครั้งนี้ = เปิดหน้าต่างรายละเอียด แทนการกางแผ่นเล็ก
     * วงรับการแตะกว้างกว่าป้ายที่วาด (ป้ายรัศมี 9.5dp นิ้วกดให้โดนพอดีไม่ได้)
     */
    boolean helpHit(float x, float y) {
        if (cur.kind != NUM || !cur.help || getWidth() <= 0) return false;
        float r = Math.min(getWidth(), getHeight()) / 2f - INSET_DP * d;
        float bx = getWidth() / 2f + r * BADGE_AT, by = getHeight() / 2f - r * BADGE_AT;
        float hit = 17f * d;
        return (x - bx) * (x - bx) + (y - by) * (y - by) <= hit * hit;
    }

    private Drawable icon(int cat) {
        if (cat < 0 || cat >= icons.length) return null;
        if (icons[cat] == null) {
            Drawable dr = getContext().getDrawable(Ui.catIconRes((byte) cat)).mutate();
            dr.setTint(Ui.catColor((byte) cat));
            icons[cat] = dr;
        }
        return icons[cat];
    }

    private static int mix(int a, int b, float t) {
        if (t <= 0f) return a;
        if (t >= 1f) return b;
        int aa = (a >>> 24), ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24), br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8)
                | (int) (ab + (bb - ab) * t);
    }

    private static int ringColor(Face f) {
        return f.collected ? Ui.GREEN : f.color;
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float ring = 3f * d;
        float r = Math.min(w, h) / 2f - INSET_DP * d;
        long now = SystemClock.uptimeMillis();

        // ความคืบหน้าของการเลื่อน 0 ถึง 1 (1 = ไม่ได้เลื่อน) ออกตัวเร็วแล้วผ่อน
        float s = 1f;
        if (slideStart != 0) {
            float t = (float) (now - slideStart) / SLIDE_MS;
            if (t >= 1f) {
                slideStart = 0;
            } else {
                float u = 1f - Math.max(0f, t);
                s = 1f - u * u * u;
            }
        }
        boolean sliding = slideStart != 0;

        // พื้นกับกรอบ: สีไล่จากของหน้าเก่าไปหน้าใหม่ระหว่างเลื่อน
        int fillNew = cur.collected ? 0xF00B2318 : 0xEB090D13;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(sliding ? mix(old.collected ? 0xF00B2318 : 0xEB090D13, fillNew, s) : fillNew);
        cv.drawCircle(cx, cy, r, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(ring);
        paint.setColor(sliding ? mix(ringColor(old), ringColor(cur), s) : ringColor(cur));
        cv.drawCircle(cx, cy, r, paint);

        // เส้นวิ่งรอบวงระหว่างกดค้าง เริ่มจากด้านบน วิ่งตามเข็ม
        if (hold > 0f && cur.kind == NUM && !sliding) {
            oval.set(cx - r, cy - r, cx + r, cy + r);
            paint.setStrokeWidth(ring + 2.5f * d);
            paint.setColor(cur.collected ? cur.color : Ui.GREEN);
            cv.drawArc(oval, -90, 360f * Math.min(1f, hold), false, paint);
        }

        if (sliding) {
            // หน้าเก่าเลื่อนออกทางซ้าย หน้าใหม่เลื่อนเข้าจากทางขวา ตัดขอบตามวง
            float span = r * 1.9f;
            clip.reset();
            clip.addCircle(cx, cy, r - ring / 2f, Path.Direction.CW);
            cv.save();
            cv.clipPath(clip);
            drawFace(cv, old, cx - span * s, cy, r, 1f - s, now);
            drawFace(cv, cur, cx + span * (1f - s), cy, r, s, now);
            cv.restore();
        } else {
            drawFace(cv, cur, cx, cy, r, 1f, now);
        }

        drawBadges(cv, cur, cx, cy, r, sliding ? s : 1f);

        if (sliding || (cur.kind == CHECK && now - checkStart < CHECK_IN_MS)) postInvalidateOnAnimation();
    }

    /** วาดของกลางวงหนึ่งหน้า โดยมีจุดกลางอยู่ที่ (cx, cy) ความทึบ a (0 ถึง 1) */
    private void drawFace(Canvas cv, Face f, float cx, float cy, float r, float a, long now) {
        int alpha = Math.round(255 * Math.max(0f, Math.min(1f, a)));
        if (alpha <= 0) return;
        if (f.kind == LOCK) {
            drawLockedChest(cv, cx, cy, r);
            return;
        }
        if (f.kind == CHECK) {
            // เครื่องหมายถูกวาดตัวเองจากซ้ายไปขวา
            float k = r * 0.44f;
            path.reset();
            path.moveTo(cx - k, cy + k * 0.08f);
            path.lineTo(cx - k * 0.26f, cy + k * 0.78f);
            path.lineTo(cx + k * 1.02f, cy - k * 0.66f);
            float p = Math.min(1f, Math.max(0.05f, (float) (now - checkStart) / CHECK_IN_MS));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(5.5f * d);
            paint.setColor(Ui.GREEN);
            paint.setAlpha(alpha);
            if (p >= 1f) {
                cv.drawPath(path, paint);
            } else {
                measure.setPath(path, false);
                part.reset();
                measure.getSegment(0f, measure.getLength() * p, part, true);
                cv.drawPath(part, paint);
            }
            paint.setAlpha(255);
            return;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        if (f.kind == MSG) {
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setColor(Ui.GREEN);
            paint.setAlpha(alpha);
            paint.setTextSize(spMsg);
            cv.drawText(f.msg, cx, cy - (paint.descent() + paint.ascent()) / 2f, paint);
            paint.setAlpha(255);
            return;
        }
        // ตัวเลข: x, y ตัวหนา ความสูงตัวเล็กจางลง
        boolean hasZ = !f.z.isEmpty();
        float gap = 1.5f * d;
        float total = spBig * 2 + gap + (hasZ ? spSmall + gap : 0);
        float top = cy - total / 2f;
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setColor(Ui.TEXT);
        paint.setAlpha(alpha);
        paint.setTextSize(spBig);
        cv.drawText(f.x, cx, top + spBig * 0.86f, paint);
        cv.drawText(f.y, cx, top + spBig + gap + spBig * 0.86f, paint);
        if (hasZ) {
            paint.setTypeface(Typeface.DEFAULT);
            paint.setColor(f.collected ? Ui.GREEN : Ui.SUB);
            paint.setAlpha(alpha);
            paint.setTextSize(spSmall);
            cv.drawText(f.z, cx, top + spBig * 2 + gap * 2 + spSmall * 0.86f, paint);
        }
        paint.setAlpha(255);
    }

    /**
     * ป้ายกลมเล็กที่ขอบ ค่อย ๆ ชัดขึ้นระหว่างเลื่อน: ชนิดจุด (ซ้ายบน) · เครื่องหมาย ? เมื่อมีรายละเอียดให้อ่าน (ขวาบน)
     * · เครื่องหมายถูกเมื่อเก็บแล้ว (ขวาบน ถ้าตรงนั้นมี ? อยู่แล้วย้ายลงขวาล่าง)
     */
    private void drawBadges(Canvas cv, Face f, float cx, float cy, float r, float a) {
        if (f.kind != NUM) return;
        int alpha = Math.round(255 * Math.max(0f, Math.min(1f, a)));
        Drawable icon = icon(f.cat);
        if (icon != null) {
            // เจ้าของสั่ง 4 ธ.ค. 2026 "ตอนย่อ show mini icon ว่าเป็นกล่อง จุดปริศนา หรือมอน ถ้ามอน icon ต้องสีแดง"
            float tr = 9.5f * d;
            float tx = cx - r * BADGE_AT, ty = cy - r * BADGE_AT;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF0B1119);
            paint.setAlpha(alpha);
            cv.drawCircle(tx, ty, tr, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f * d);
            paint.setColor(f.color);
            paint.setAlpha(alpha);
            cv.drawCircle(tx, ty, tr, paint);
            // ไอคอนสูงไม่เกิน 1.25 เท่าของรัศมี และกว้างไม่เกิน 1.45 เท่า (รูปหีบกว้างกว่าสูง รูปมอนสเตอร์สูงกว่ากว้าง)
            float ih = tr * 1.25f;
            float iw = ih * icon.getIntrinsicWidth() / Math.max(1, icon.getIntrinsicHeight());
            if (iw > tr * 1.45f) {
                ih *= tr * 1.45f / iw;
                iw = tr * 1.45f;
            }
            icon.setBounds(Math.round(tx - iw / 2f), Math.round(ty - ih / 2f), Math.round(tx + iw / 2f), Math.round(ty + ih / 2f));
            icon.setAlpha(alpha);
            icon.draw(cv);
        }
        if (f.help) {
            // เจ้าของสั่ง 4 ธ.ค. 2026 "กล่องที่เป็นเควสต่อเรื่อง ให้ทำเครื่องหมาย ? icon ขวาบนตอนย่อเป็นวงกลม"
            float hr = 9.5f * d;
            float hx = cx + r * BADGE_AT, hy = cy - r * BADGE_AT;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Ui.ACCENT);
            paint.setAlpha(alpha);
            cv.drawCircle(hx, hy, hr, paint);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(spHelp);
            paint.setColor(Ui.ON_ACCENT);
            paint.setAlpha(alpha);
            cv.drawText("?", hx, hy - (paint.descent() + paint.ascent()) / 2f, paint);
        }
        if (f.collected) {
            float br = 8.5f * d;
            float bx = cx + r * BADGE_AT, by = f.help ? cy + r * BADGE_AT : cy - r * BADGE_AT;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Ui.GREEN);
            paint.setAlpha(alpha);
            cv.drawCircle(bx, by, br, paint);
            path.reset();
            path.moveTo(bx - br * 0.45f, by + br * 0.02f);
            path.lineTo(bx - br * 0.1f, by + br * 0.38f);
            path.lineTo(bx + br * 0.48f, by - br * 0.32f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f * d);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(0xFF04140C);
            paint.setAlpha(alpha);
            cv.drawPath(path, paint);
        }
        paint.setAlpha(255);
    }

    /**
     * หีบสีเทาแบบไอคอนหีบบนแผนที่ (ฝากับตัวหีบเป็นแผ่นเรียบสองชิ้น มีร่องคั่น) แล้วคล้องแม่กุญแจสีทองตรงกลางแทนห่วง
     * เจ้าของสั่ง 4 ธ.ค. 2026: "icon ตอนย่อ เป็นรูปกล่อง แต่ถูกแม่กุญแจล็อค และกล่องเป็นสีเทา"
     */
    private void drawLockedChest(Canvas cv, float cx, float cy, float r) {
        float cw = r * 1.24f;          // กว้างของหีบ
        float lidH = r * 0.40f;        // สูงของฝา
        float bodyH = r * 0.50f;       // สูงของตัวหีบ
        float seam = r * 0.09f;        // ร่องระหว่างฝากับตัว
        float top = cy - (lidH + seam + bodyH) / 2f + r * 0.02f;
        float left = cx - cw / 2f;
        float rad = r * 0.10f;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.LOCK);
        box.set(left, top, left + cw, top + lidH);
        cv.drawRoundRect(box, rad * 1.6f, rad * 1.6f, paint);
        // ขอบล่างของฝาเป็นเหลี่ยม (โค้งเฉพาะมุมบน)
        cv.drawRect(left, top + lidH / 2f, left + cw, top + lidH, paint);
        paint.setColor(0xFF808A9A);
        box.set(left + cw * 0.02f, top + lidH + seam, left + cw * 0.98f, top + lidH + seam + bodyH);
        cv.drawRoundRect(box, rad, rad, paint);
        cv.drawRect(box.left, box.top, box.right, box.top + bodyH / 2f, paint);

        // แม่กุญแจ: ห่วงโค้งด้านบน กับตัวกุญแจสี่เหลี่ยมมน คร่อมร่องของหีบ
        float pw = r * 0.50f, ph = r * 0.40f;
        float py = top + lidH + seam / 2f - ph * 0.30f;   // ขอบบนของตัวกุญแจ
        float sr = pw * 0.30f;                             // รัศมีห่วง
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.BUTT);
        // ขอบมืดรอบแม่กุญแจ ให้ลอยออกจากหีบ
        paint.setColor(0xF0090D13);
        paint.setStrokeWidth(pw * 0.20f + 3f * d);
        oval.set(cx - sr, py - sr * 1.25f, cx + sr, py + sr * 0.75f);
        cv.drawArc(oval, 180, 180, false, paint);
        paint.setStyle(Paint.Style.FILL);
        box.set(cx - pw / 2f - 1.5f * d, py - 1.5f * d, cx + pw / 2f + 1.5f * d, py + ph + 1.5f * d);
        cv.drawRoundRect(box, pw * 0.20f, pw * 0.20f, paint);
        // ตัวแม่กุญแจสีทอง
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Ui.GOLD);
        paint.setStrokeWidth(pw * 0.20f);
        cv.drawArc(oval, 180, 180, false, paint);
        cv.drawLine(cx - sr, py - sr * 0.25f, cx - sr, py + 1f, paint);
        cv.drawLine(cx + sr, py - sr * 0.25f, cx + sr, py + 1f, paint);
        paint.setStyle(Paint.Style.FILL);
        box.set(cx - pw / 2f, py, cx + pw / 2f, py + ph);
        cv.drawRoundRect(box, pw * 0.16f, pw * 0.16f, paint);
        // รูกุญแจ
        paint.setColor(0xFF2A1F05);
        cv.drawCircle(cx, py + ph * 0.42f, pw * 0.11f, paint);
        box.set(cx - pw * 0.05f, py + ph * 0.42f, cx + pw * 0.05f, py + ph * 0.78f);
        cv.drawRect(box, paint);
    }
}
