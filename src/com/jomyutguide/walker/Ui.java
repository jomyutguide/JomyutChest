package com.jomyutguide.walker;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.jomyutguide.walker.core.L;
import com.jomyutguide.walker.core.Pt;
import com.jomyutguide.walker.core.Walker;

/**
 * สี ขนาด และชิ้นส่วนหน้าจอที่ใช้ซ้ำ (สร้างด้วยโค้ดล้วน ไม่มีไฟล์ layout ไม่มีรูปภาพ ให้แอปเล็กและเปิดเร็ว)
 *
 * หน้าตา (เจ้าของสั่ง 3 ธ.ค. 2026 "ปรับ UI ให้ดู smart ล้ำ ๆ"): พื้นน้ำเงินเข้มเกือบดำ ตัวเลขแบบแผงเครื่องมือ
 * สีหลักฟ้าอมเขียว เขียว = เก็บแล้ว เสมอทุกที่ สีของชนิดจุด (ทอง ฟ้า แดง) ใช้กับกรอบและป้ายของจุดนั้น
 */
final class Ui {
    static final int BG = 0xFF090D13;
    static final int CARD = 0xFF111823;
    static final int CARD_HI = 0xFF172131;
    static final int LINE = 0xFF243145;
    static final int TEXT = 0xFFEAF2FF;
    static final int SOFT = 0xFFC9D6EA;
    static final int SUB = 0xFF8B9CB6;
    /** สีหลักของแอป */
    static final int ACCENT = 0xFF3DE1D0;
    static final int ON_ACCENT = 0xFF03201D;
    static final int GOLD = 0xFFF2C14E;
    static final int BLUE = 0xFF6CB6FF;
    static final int RED = 0xFFFF7B72;
    /** สีของจุดเก็บของสะสมประจำแมพ */
    static final int VIOLET = 0xFFC79BFF;
    /** สีเทาของช่องล็อก (หีบที่บัญชีนี้ยังไม่เห็น) */
    static final int LOCK = 0xFF9AA4B4;
    /** เก็บแล้ว */
    static final int GREEN = 0xFF3EE089;

    private Ui() {
    }

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    static float sp(Context c, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, c.getResources().getDisplayMetrics());
    }

    static int catColor(byte cat) {
        return cat == Pt.CHEST ? GOLD : cat == Pt.PUZZLE ? BLUE : cat == Pt.COLLECT ? VIOLET : RED;
    }

    /** รูปของชนิดจุด ชุดเดียวกับที่หน้าสำรวจของเว็บใช้ (หีบ ปริศนา มอนสเตอร์ ของสะสม) ไฟล์อยู่ res/drawable-nodpi/cat_*.webp */
    static int catIconRes(byte cat) {
        return cat == Pt.CHEST ? R.drawable.cat_chest : cat == Pt.PUZZLE ? R.drawable.cat_puzzle
                : cat == Pt.COLLECT ? R.drawable.cat_collect : R.drawable.cat_monster;
    }

    /**
     * ใส่ไอคอนของชนิดจุดไว้หน้าข้อความ ย้อมสีเดียวกับตัวหนังสือ (ภาพต้นฉบับเป็นสีขาว) · cat ติดลบ = เอาไอคอนออก
     * เจ้าของสั่ง 4 ธ.ค. 2026: "ตรงซ้ายบน เอา icon แต่ละแบบมาแสดงด้วย แบบที่เว็บ ตรงหีบ จุดปริศนา มอน"
     */
    static void catIcon(TextView t, int cat, float heightDp, int color) {
        if (cat < 0) {
            t.setCompoundDrawables(null, null, null, null);
            return;
        }
        Context c = t.getContext();
        Drawable d = c.getDrawable(catIconRes((byte) cat)).mutate();
        int h = dp(c, heightDp);
        int w = Math.round(h * (float) d.getIntrinsicWidth() / Math.max(1, d.getIntrinsicHeight()));
        d.setBounds(0, 0, w, h);
        d.setTint(color);
        t.setCompoundDrawables(d, null, null, null);
        t.setCompoundDrawablePadding(dp(c, 5));
    }

    /** สีเดิมแต่จางลง ใช้เป็นพื้นของป้าย */
    static int tint(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    static GradientDrawable box(Context c, int fill, float radiusDp, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        if (stroke != 0) g.setStroke(Math.max(1, dp(c, 1)), stroke);
        return g;
    }

    static Drawable pressable(Context c, int fill, float radiusDp, int stroke) {
        GradientDrawable g = box(c, fill, radiusDp, stroke);
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), g, box(c, 0xFFFFFFFF, radiusDp, 0));
    }

    /** พื้นปุ่มหลัก ไล่สีจากสีหลักไปเขียว */
    static Drawable primaryBg(Context c, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] {ACCENT, GREEN});
        g.setCornerRadius(dp(c, radiusDp));
        return new RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), g, box(c, 0xFFFFFFFF, radiusDp, 0));
    }

    static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** ตัวเลขแบบแผงเครื่องมือ: ตัวหนา ความกว้างเท่ากันทุกหลัก เลขเปลี่ยนแล้วตำแหน่งไม่กระตุก */
    static TextView number(Context c, float sp, int color) {
        TextView t = text(c, "", sp, color, true);
        t.setFontFeatureSettings("tnum");
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** ปุ่มข้อความ: primary = ปุ่มหลักไล่สี ไม่งั้นเป็นปุ่มขอบ */
    static TextView button(Context c, CharSequence label, boolean primary) {
        TextView t = text(c, label, 15, primary ? ON_ACCENT : TEXT, primary);
        t.setGravity(Gravity.CENTER);
        t.setBackground(primary ? primaryBg(c, 12) : pressable(c, CARD_HI, 12, LINE));
        int h = dp(c, 14), v = dp(c, 11);
        t.setPadding(h, v, h, v);
        t.setClickable(true);
        t.setFocusable(true);
        t.setMinWidth(dp(c, 56));
        return t;
    }

    /** ป้ายเล็กกดได้ (ตัวกรอง ทางลัด) */
    static TextView pill(Context c, CharSequence label, int color) {
        TextView t = text(c, label, 13, color, false);
        t.setPadding(dp(c, 12), dp(c, 7), dp(c, 12), dp(c, 7));
        t.setBackground(pressable(c, tint(color, 0x1F), 20, tint(color, 0x99)));
        t.setSingleLine(true);
        return t;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    static LinearLayout.LayoutParams lpMargin(int w, int h, float weight, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, weight);
        p.setMargins(l, t, r, b);
        return p;
    }

    /**
     * ข้อความของช่องล็อก ใช้คำเดียวกันทุกที่ (ป้ายข้างปุ่มลอย แผ่นเล็ก หน้าแอป) ตามภาษาที่เลือก
     * เจ้าของสั่ง 4 ธ.ค. 2026: "ต้องแสดงว่า ข้อมูลกล่องถูกล็อกสำหรับสมาชิก หรือผู้สนับสนุนรายเดือน"
     */
    static String lockTitle() {
        return L.t("ข้อมูลกล่องถูกล็อก", "Chest data locked", "宝箱数据已锁定");
    }

    static String lockWho() {
        return L.t("สำหรับสมาชิกกิลด์ หรือผู้สนับสนุนรายเดือน", "For guild members or monthly supporters", "仅限帮会成员或月度赞助者");
    }

    /** บรรทัดบอกจำนวนจุดที่ล็อกของเมืองที่เดินอยู่ */
    static String lockCount(Walker w) {
        return L.f("เมืองนี้ยังมีอีก %d จุด", "This map has %d more points", "本地图还有 %d 个点", w.city.hidden);
    }

    /**
     * บรรทัดสั้นบอกว่าข้อมูลกล่องล็อกไว้กี่จุด โชว์ตลอดในแผ่นเล็กของปุ่มลอยกับหน้าแอป (ไม่ต้องเดินไปถึงช่องล็อกก่อน)
     * เจ้าของสั่ง 4 ธ.ค. 2026: "ต้องแสดงด้วยว่า ข้อมูลกล่อง lock ไว้กี่กล่องด้วย"
     */
    static String lockLine(int hidden) {
        return L.f("ข้อมูลกล่องล็อกไว้ %d จุด", "%d points locked", "已锁定 %d 个点", hidden);
    }

    /** ลำดับของจุดที่ดูอยู่ ในบรรดาจุดที่บัญชีนี้เห็น (ตามตัวกรอง) ใช้เป็นป้ายของปุ่ม ไปจุดที่ */
    static String posText(Walker w) {
        int n = w.count();
        if (w.atLock() || w.current() == null) return L.f("ไปจุดที่ (1 ถึง %d)", "Go to point (1 to %d)", "跳到第几点 (1 到 %d)", n);
        return L.f("จุดที่ %d จาก %d", "Point %d of %d", "第 %d / %d 点", w.position(), n);
    }

    static String signed(int v) {
        return v > 0 ? "+" + v : String.valueOf(v);
    }

    /** สรุปสั้น: เก็บไปเท่าไหร่ เหลือเท่าไหร่ ใช้ทั้งแผ่นลอย หน้าเดินเก็บ และหน้ารายการ */
    static String summary(int done, int total) {
        return L.f("เก็บแล้ว %d จาก %d   เหลือ %d", "Collected %d of %d   %d left", "已收集 %d/%d   剩余 %d", done, total, Math.max(0, total - done));
    }

    /** สรุปแบบไม่บอกจำนวนทั้งหมด (ใช้คู่กับป้ายลำดับจุดที่บอกจำนวนทั้งหมดอยู่แล้ว) */
    static String summaryShort(int done, int total) {
        return L.f("เก็บแล้ว %d   เหลือ %d", "Collected %d   %d left", "已收集 %d   剩余 %d", done, Math.max(0, total - done));
    }

    /** ประโยคบอกทางจากตำแหน่งล่าสุด ใช้ทั้งหน้าหลักและปุ่มลอย */
    static String guideText(Walker w) {
        if (w.current() == null) return "";
        Walker.Guide g = w.guide();
        if (!g.hasRef) return L.t("จุดเริ่มของเส้นทาง", "Start of the route", "路线起点");
        // ดูจุดที่ตัวละครยืนอยู่ (จุดที่เพิ่งติ๊ก หรือเพิ่งเอาติ๊กออก) ไม่ต้องบอกระยะ 0
        if (g.dx == 0 && g.dy == 0) {
            return w.currentDone() ? L.t("จุดล่าสุดที่เก็บ ตัวละครอยู่ตรงนี้", "Last collected point, your character is here", "刚收集的点，角色就在这里")
                    : L.t("ตัวละครอยู่ที่จุดนี้", "Your character is at this point", "角色就在此点");
        }
        StringBuilder b = new StringBuilder(L.t("จากจุดก่อน ระยะ ", "From the last point: distance ", "距上一点 ")).append(g.dist)
                .append("   x ").append(signed(g.dx)).append("   y ").append(signed(g.dy));
        if (g.hasDz) {
            b.append("   ");
            if (g.dz == 0) b.append(L.t("ระดับเดิม", "same height", "同一高度"));
            else if (g.dz > 0) b.append(L.t("สูงขึ้น ", "up ", "上升 ")).append(g.dz);
            else b.append(L.t("ต่ำลง ", "down ", "下降 ")).append(-g.dz);
        }
        return b.toString();
    }

    /** บรรทัดเตือนเรื่องฉากย่อย (ถ้ำ ใต้น้ำ) หรือ null */
    static String sceneText(Walker w) {
        Pt p = w.current();
        if (p == null) return null;
        Walker.Guide g = w.guide();
        if (g.enter != null) return L.f("ต้องเข้าไปใน %s ก่อน", "Enter %s first", "需先进入 %s", g.enter);
        if (g.leave != null) return L.f("ออกจาก %s กลับแผนที่หลัก", "Leave %s, back to the main map", "离开 %s 回到主地图", g.leave);
        if (p.where != null) return L.f("อยู่ใน %s", "Inside %s", "位于 %s", p.where);
        return null;
    }

    /** พิกัดบรรทัดเดียว เช่น 314, 545 สูง 719 */
    static String coordLine(Pt p) {
        return p.x + ", " + p.y + (p.hasZ ? "   " + L.t("สูง", "Height", "高度") + " " + p.z : "");
    }

    /** แถบความคืบหน้าแบบบาง วาดเอง เบากว่า ProgressBar ของระบบ */
    static final class Bar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float frac;

        Bar(Context c) {
            super(c);
        }

        void set(int done, int total) {
            float f = total <= 0 ? 0 : Math.min(1f, (float) done / total);
            if (f != frac) { frac = f; invalidate(); }
        }

        @Override
        protected void onDraw(Canvas cv) {
            float h = getHeight(), w = getWidth(), r = h / 2;
            paint.setColor(LINE);
            cv.drawRoundRect(0, 0, w, h, r, r, paint);
            if (frac > 0) {
                paint.setColor(GREEN);
                cv.drawRoundRect(0, 0, Math.max(h, w * frac), h, r, r, paint);
            }
        }
    }

    /** วงแหวนความคืบหน้า มีเปอร์เซ็นต์ตรงกลาง */
    static final class Ring extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private float frac;
        private String label = "0%";

        Ring(Context c) {
            super(c);
        }

        void set(int done, int total) {
            frac = total <= 0 ? 0 : Math.min(1f, (float) done / total);
            // ปัดลง: ยังไม่ครบจริงต้องไม่ขึ้น 100%
            label = (total > 0 ? (int) Math.floor(100.0 * done / total) : 0) + "%";
            invalidate();
        }

        @Override
        protected void onDraw(Canvas cv) {
            float s = Math.min(getWidth(), getHeight());
            float stroke = Math.max(dp(getContext(), 3), s * 0.09f);
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = s / 2f - stroke / 2f - 1;
            oval.set(cx - r, cy - r, cx + r, cy + r);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(LINE);
            cv.drawOval(oval, paint);
            if (frac > 0) {
                paint.setColor(frac >= 1f ? GREEN : ACCENT);
                cv.drawArc(oval, -90, 360 * frac, false, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(frac >= 1f ? GREEN : TEXT);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(s * 0.25f);
            cv.drawText(label, cx, cy - (paint.descent() + paint.ascent()) / 2f, paint);
        }
    }

    /**
     * ตัวอ่านพิกัดแบบแผงเครื่องมือ สามช่อง X Y สูง ตัวเลขใหญ่ ป้ายอยู่บนตรงกลางช่อง
     * เจ้าของสั่ง 4 ธ.ค. 2026 "ขยายขนาด X Y สูง ให้เห็นชัดหน่อย": ตัวเลขใหญ่เท่าที่ช่องรับได้ (เลขยาวหรือจอแคบ = ย่อเองให้พอดี ไม่ถูกตัด)
     * ป้ายเป็นตัวหนาสีสว่าง ไม่ใช่ตัวจิ๋วสีจางแบบเดิม ขนาดตัวเลขคิดเองจากความกว้างจริง ไม่พึ่งตัวปรับขนาดอัตโนมัติของระบบ (ใช้ได้ทุกรุ่น ผลเท่ากันทุกครั้ง)
     */
    static final class Readout extends LinearLayout {
        private final TextView vx, vy, vz;
        private final LinearLayout cellZ;
        private final View sepZ;
        private final Paint probe = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float maxPx, minPx;
        private float curPx;
        private String sx = "", sy = "", sz = "";
        private final Runnable refit = new Runnable() {
            public void run() {
                fit();
            }
        };

        Readout(Context c, float numberSp, float labelSp) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            maxPx = sp(c, numberSp);
            minPx = sp(c, 14);
            curPx = maxPx;
            vx = value(c, numberSp, TEXT);
            vy = value(c, numberSp, TEXT);
            vz = value(c, numberSp, ACCENT);
            probe.setTypeface(Typeface.DEFAULT_BOLD);
            probe.setFontFeatureSettings("tnum");
            addView(cell(c, "X", vx, labelSp), lp(0, LayoutParams.WRAP_CONTENT, 1));
            addView(sep(c));
            addView(cell(c, "Y", vy, labelSp), lp(0, LayoutParams.WRAP_CONTENT, 1));
            sepZ = sep(c);
            addView(sepZ);
            cellZ = cell(c, L.t("สูง", "Height", "高度"), vz, labelSp);
            addView(cellZ, lp(0, LayoutParams.WRAP_CONTENT, 1));
        }

        private static TextView value(Context c, float sp, int color) {
            TextView t = text(c, "", sp, color, true);
            t.setFontFeatureSettings("tnum");
            t.setMaxLines(1);
            t.setIncludeFontPadding(false);
            t.setGravity(Gravity.CENTER);
            return t;
        }

        private static LinearLayout cell(Context c, String label, TextView value, float labelSp) {
            LinearLayout l = col(c);
            l.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView cap = text(c, label, labelSp, SOFT, true);
            cap.setLetterSpacing(0.06f);
            cap.setIncludeFontPadding(false);
            cap.setGravity(Gravity.CENTER);
            l.addView(cap, lp(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, 0));
            l.addView(value, lpMargin(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, 0, 0, dp(c, 3), 0, 0));
            return l;
        }

        private static View sep(Context c) {
            View v = new View(c);
            v.setBackgroundColor(LINE);
            v.setLayoutParams(lpMargin(Math.max(1, dp(c, 1)), dp(c, 34), 0, dp(c, 4), 0, dp(c, 4), 0));
            return v;
        }

        void set(Pt p) {
            sx = String.valueOf(p.x);
            sy = String.valueOf(p.y);
            sz = p.hasZ ? String.valueOf(p.z) : "";
            vx.setText(sx);
            vy.setText(sy);
            vz.setText(sz);
            cellZ.setVisibility(p.hasZ ? VISIBLE : GONE);
            sepZ.setVisibility(p.hasZ ? VISIBLE : GONE);
            fit();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            if (w != ow) post(refit); // เปลี่ยนขนาดตัวหนังสือระหว่างจัดวางไม่ได้ ทำรอบถัดไป
        }

        /** ตัวเลขทั้งสามช่องใช้ขนาดเดียวกัน: ใหญ่สุดที่เลขตัวยาวที่สุดยังอยู่ในช่อง */
        private void fit() {
            int w = getWidth() - getPaddingLeft() - getPaddingRight();
            if (w <= 0) return;
            boolean hasZ = cellZ.getVisibility() == VISIBLE;
            int cells = hasZ ? 3 : 2;
            float avail = (w - (cells - 1) * dp(getContext(), 9)) / (float) cells - dp(getContext(), 4);
            probe.setTextSize(maxPx);
            float need = Math.max(probe.measureText(sx), probe.measureText(sy));
            if (hasZ) need = Math.max(need, probe.measureText(sz));
            float px = need <= avail || need <= 0 ? maxPx : Math.max(minPx, (float) Math.floor(maxPx * avail / need));
            if (px == curPx) return;
            curPx = px;
            vx.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
            vy.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
            vz.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        }
    }
}
