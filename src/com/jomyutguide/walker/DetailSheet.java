package com.jomyutguide.walker;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.jomyutguide.walker.core.L;
import com.jomyutguide.walker.core.Pt;

/**
 * หน้าต่างรายละเอียดของจุด (กดเครื่องหมาย ? แล้วเด้งขึ้นมาให้อ่าน) เนื้อหาชุดเดียวกับหน้าต่างวิธีทำบนเว็บ:
 * ชนิดจุด ชื่อ พิกัด ฉากย่อย วิธีทำเต็ม และภาพประกอบถ้ามี
 * เจ้าของสั่ง 4 ธ.ค. 2026: "ให้มีเครื่องหมาย ? เพื่อให้กดแล้วอ่านรายละเอียดเพิ่มเติมของกล่องนั้น ๆ ได้ เหมือนในเว็บ
 * เป็น popup แสดงขึ้นมาให้อ่าน พร้อมภาพประกอบด้วย ถ้ามี"
 *
 * ตัวนี้สร้างแค่การ์ด ผู้เรียกเป็นคนวางลงจอ (ปุ่มลอยวางในหน้าต่างลอยของตัวเอง หน้าแอปวางทับหน้าปัจจุบัน) และเป็นคนปิด
 * ภาพโหลดตอนสร้างการ์ดเท่านั้น (ดู Images) ไม่มีการ์ดค้างไว้เบื้องหลัง
 */
final class DetailSheet {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private DetailSheet() {
    }

    /** ส่วนเนื้อหาที่เลื่อนได้ สูงไม่เกิน max (เนื้อหาสั้นการ์ดก็เตี้ยตาม ยาวเกินจอก็เลื่อนอ่าน) */
    private static final class CapScroll extends ScrollView {
        private final int max;

        CapScroll(Context c, int max) {
            super(c);
            this.max = max;
        }

        @Override
        protected void onMeasure(int w, int h) {
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
        }
    }

    /**
     * @param done   จุดนี้ติ๊กเก็บแล้ว (กรอบเขียว)
     * @param scene  บรรทัดเตือนเรื่องฉากย่อย หรือ null
     * @param width  ความกว้างของการ์ด (พิกเซล) ผู้เรียกใช้ค่าเดียวกันตอนวาง
     * @param maxH   ความสูงสูงสุดของการ์ด (พิกเซล)
     */
    static View build(final Context c, Pt p, boolean done, String scene, int width, int maxH, final Runnable onClose) {
        int g16 = Ui.dp(c, 16), g12 = Ui.dp(c, 12), g8 = Ui.dp(c, 8);
        int col = done ? Ui.GREEN : Ui.catColor(p.cat);
        LinearLayout card = Ui.col(c);
        card.setBackground(Ui.box(c, 0xFA0C121B, 16, Ui.tint(col, 0xCC)));
        card.setPadding(g16, g12, g16, g12);
        card.setClickable(true); // แตะบนการ์ดต้องไม่ทะลุไปโดนพื้นหลัง (ซึ่งแตะแล้วปิด)

        // หัว: ชนิดจุด กับปุ่มปิด
        LinearLayout head = Ui.row(c);
        TextView badge = Ui.text(c, Pt.catName(p.cat) + (done ? "  ✓ " + L.t("เก็บแล้ว", "Collected", "已收集") : ""), 12, col, true);
        badge.setPadding(Ui.dp(c, 9), Ui.dp(c, 3), Ui.dp(c, 9), Ui.dp(c, 3));
        badge.setBackground(Ui.box(c, Ui.tint(col, 0x30), 20, 0));
        Ui.catIcon(badge, p.cat, 14, col);
        head.addView(badge);
        head.addView(new View(c), Ui.lp(0, 1, 1));
        TextView x = Ui.text(c, "✕", 16, Ui.SOFT, true);
        x.setGravity(Gravity.CENTER);
        x.setBackground(Ui.pressable(c, 0x00000000, 10, Ui.LINE));
        x.setContentDescription(L.t("ปิดหน้าต่างรายละเอียด", "Close details", "关闭详情"));
        x.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                onClose.run();
            }
        });
        head.addView(x, Ui.lp(Ui.dp(c, 36), Ui.dp(c, 32), 0));
        card.addView(head);

        // เนื้อหา: ส่วนหัวกับส่วนท้ายของการ์ดกินราว 120dp ที่เหลือเป็นของเนื้อหา
        CapScroll sv = new CapScroll(c, Math.max(Ui.dp(c, 120), maxH - Ui.dp(c, 124)));
        LinearLayout body = Ui.col(c);
        sv.addView(body, new ScrollView.LayoutParams(MATCH, WRAP));
        if (p.title != null) {
            TextView t = Ui.text(c, p.title, 17, Ui.TEXT, true);
            body.addView(t, Ui.lpMargin(MATCH, WRAP, 0, 0, g8, 0, 0));
        }
        TextView co = Ui.number(c, 19, Ui.TEXT);
        co.setText(Ui.coordLine(p));
        co.setBackground(Ui.box(c, Ui.CARD_HI, 10, Ui.LINE));
        co.setPadding(g12, Ui.dp(c, 6), g12, Ui.dp(c, 6));
        body.addView(co, Ui.lpMargin(WRAP, WRAP, 0, 0, g8, 0, 0));
        if (scene != null) body.addView(Ui.text(c, scene, 13, Ui.GOLD, false), Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(c, 6), 0, 0));
        if (p.body != null) {
            TextView t = Ui.text(c, p.body, 14.5f, Ui.SOFT, false);
            t.setLineSpacing(0, 1.2f);
            body.addView(t, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(c, 10), 0, 0));
        }
        int inner = width - 2 * g16;
        if (p.imgs != null) {
            for (String line : p.imgs.split("\n")) addImage(c, body, line, inner);
        }
        card.addView(sv, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(c, 2), 0, 0));

        TextView close = Ui.button(c, L.t("ปิด", "Close", "关闭"), false);
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                onClose.run();
            }
        });
        card.addView(close, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(c, 10), 0, 0));
        return card;
    }

    /** ภาพหนึ่งภาพ: ภาพเล็ก (ไอคอนของวิธีเล่น) วางคู่กับคำบรรยาย ภาพใหญ่เต็มความกว้างของการ์ด คำบรรยายอยู่ใต้ภาพ */
    private static void addImage(Context c, LinearLayout body, String line, int inner) {
        String[] f = line.split("\t", 4);
        if (f.length < 3 || !Images.allowed(f[0])) return;
        int w, h;
        try {
            w = Integer.parseInt(f[1]);
            h = Integer.parseInt(f[2]);
        } catch (NumberFormatException e) {
            return;
        }
        String cap = f.length > 3 && !f[3].isEmpty() ? f[3] : null;
        final ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setBackground(Ui.box(c, Ui.CARD_HI, 10, Ui.LINE));
        final TextView fail = Ui.text(c, L.t("โหลดภาพไม่ได้ เช็กอินเทอร์เน็ต", "Could not load the image, check your internet", "图片加载失败，请检查网络"), 12, Ui.SUB, false);
        fail.setVisibility(View.GONE);
        Runnable onFail = new Runnable() {
            public void run() {
                iv.setVisibility(View.GONE);
                fail.setVisibility(View.VISIBLE);
            }
        };
        boolean small = w > 0 && w < 200;
        if (small) {
            // ไอคอน: สูงไม่เกิน 64dp คงสัดส่วน คำบรรยายอยู่ข้างขวา
            int ih = Ui.dp(c, 64);
            int iw = h > 0 ? Math.max(Ui.dp(c, 24), Math.round(ih * (float) w / h)) : ih;
            LinearLayout row = Ui.row(c);
            row.addView(iv, Ui.lp(iw, ih, 0));
            LinearLayout texts = Ui.col(c);
            if (cap != null) texts.addView(Ui.text(c, cap, 13.5f, Ui.TEXT, true));
            texts.addView(fail);
            row.addView(texts, Ui.lpMargin(0, WRAP, 1, Ui.dp(c, 10), 0, 0, 0));
            body.addView(row, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(c, 10), 0, 0));
            Images.load(iv, f[0], iw, onFail);
            return;
        }
        // ภาพใหญ่: จองที่ตามสัดส่วนก่อนภาพโหลดเสร็จ การ์ดจะได้ไม่ขยับตอนภาพมา
        int ih = w > 0 && h > 0 ? Math.round(inner * (float) h / w) : Math.round(inner * 0.56f);
        body.addView(iv, Ui.lpMargin(MATCH, ih, 0, 0, Ui.dp(c, 10), 0, 0));
        body.addView(fail, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(c, 4), 0, 0));
        if (cap != null) {
            TextView t = Ui.text(c, cap, 13, Ui.SOFT, false);
            t.setLineSpacing(0, 1.15f);
            body.addView(t, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(c, 4), 0, 0));
        }
        Images.load(iv, f[0], inner, onFail);
    }
}
