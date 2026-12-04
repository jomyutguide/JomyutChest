package com.jomyutguide.walker;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.graphics.Point;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.jomyutguide.walker.core.CityData;
import com.jomyutguide.walker.core.L;
import com.jomyutguide.walker.core.Pt;
import com.jomyutguide.walker.core.Walker;

/**
 * ปุ่มกลมลอยบนจอเกม (เจ้าของสั่ง 3 ธ.ค. 2026: "ต้องเป็นเครื่องมือกลม ๆ ลอย ๆ ไม่ใช่บังหน้าจอเกมหมด")
 *
 * ปุ่มกลม (ตอนย่อ) โชว์พิกัดจุดถัดไป x, y, ความสูง กรอบเป็นสีของชนิดจุด ลากย้ายได้
 *   แตะสั้น ๆ        = กางแผ่นเล็ก (คำแนะนำ วิธีทำ ลูกศรซ้ายขวาเลื่อนดูจุด ปุ่มเก็บแล้วที่กดซ้ำได้)
 *   แตะที่ป้าย ?      = เปิดหน้าต่างรายละเอียดของจุดนั้น (มีเฉพาะจุดที่มีวิธีทำ หรือต้องทำอะไรก่อน)
 *   กดค้าง 1.5 วินาที   = ติ๊กว่าเก็บแล้ว ระหว่างกดมีเส้นเขียววิ่งรอบวง ครบเวลาปุ๊บปุ่มเปลี่ยนไปโชว์จุดยังไม่เก็บถัดไปทันที
 *                      (ไม่ค้างกรอบเขียวรอ เจ้าของสั่ง 4 ธ.ค. 2026) พร้อมสรุปลอยขึ้นข้างปุ่ม (เก็บไปเท่าไหร่ เหลือเท่าไหร่)
 *   กดค้างบนกรอบเขียว = เอาติ๊กออก กรอบกลับเป็นสีเดิมของจุดนั้น
 *                      (ปุ่มเป็นกรอบเขียวเมื่อเลื่อนไปดูจุดที่เก็บแล้วด้วยลูกศร หรือเก็บครบทุกจุดแล้ว)
 *
 * เบาเครื่อง: ไม่มีตัวจับเวลาประจำ วาดใหม่เฉพาะตอนผู้ใช้กด แอนิเมชันมีเฉพาะระหว่างกดค้าง
 * ไม่อ่านและไม่แตะหน้าจอของแอปอื่น แค่แสดงหน้าต่างเล็กของตัวเองทับไว้ ส่วนที่เหลือของจอกดทะลุไปที่เกมได้ตามปกติ
 */
public final class OverlayService extends Service {
    static final String ACTION_STOP = "com.jomyutguide.walker.STOP_OVERLAY";
    static final String EXTRA_OPEN = "open";
    private static final String CHANNEL = "overlay";
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    /** ขนาดของปุ่มกลม (หน้าต่างสี่เหลี่ยมจัตุรัส วงอยู่ข้างใน ป้ายเล็กเกาะที่มุม) ขยายจาก 66 เป็น 80 ให้ป้ายไม่บังพิกัด (เจ้าของทัก 4 ธ.ค. 2026) */
    private static final int BUBBLE_DP = 80;
    /** เจ้าของกำหนด 4 ธ.ค. 2026: กดค้าง 1.5 วินาที = ติ๊กว่าเก็บแล้ว (เดิม 3 วินาที "ปรับเหลือ 2 วิพอ") */
    // ลำดับที่เจ้าของปรับ: 3 วินาที > 2 วินาที > 1.5 วินาที ("ขอกดค้าง 1.5 วิ แทน 2 วิ เหมือนนานไปหน่อย" 4 ธ.ค. 2026)
    private static final long HOLD_MS = 1500;
    private static final long HOLD_SHOW_MS = 150;
    /** ปล่อยเร็วกว่านี้นับเป็นการแตะ ช้ากว่านี้แต่ไม่ครบเวลากดค้าง = ยกเลิก ไม่ทำอะไร */
    private static final long TAP_MS = 350;
    private static final long SUMMARY_MS = 2600;
    /** เครื่องหมายถูกกลางวงหลังกดค้างเก็บสำเร็จ ค้างเท่านี้แล้วค่อยเปลี่ยนเป็นพิกัดจุดถัดไป (เจ้าของกำหนด 4 ธ.ค. 2026 ประมาณ 0.4 วินาที) */
    private static final long CHECK_FLASH_MS = 400;
    /** ป้ายบอกว่าข้อมูลกล่องถูกล็อก ค้างนานกว่าป้ายสรุป เพราะข้อความยาวกว่าและเป็นเรื่องที่ผู้ใช้ต้องอ่าน */
    private static final long LOCK_CHIP_MS = 5000;
    /** เลขลำดับจุดที่พิมพ์ได้ยาวสุด (เมืองใหญ่สุดมีพันกว่าจุด) */
    private static final int PAD_MAX_DIGITS = 5;

    private Store store;
    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private FrameLayout rootView;
    private LinearLayout panel;
    private LinearLayout mini;
    private BubbleView bubble;
    /**
     * ป้ายข้อความข้างปุ่มกลม (สรุปหลังเก็บ ข้อความล็อก) อยู่ในหน้าต่างของตัวเอง แตะทะลุได้
     * เดิมอยู่ในหน้าต่างเดียวกับปุ่มกลม ป้ายโผล่หรือหายทีไร หน้าต่างของปุ่มต้องเปลี่ยนขนาด (จองผิววาดใหม่) สองรอบต่อการเก็บหนึ่งจุด
     * ปุ่มจึงสะดุดตรงจังหวะที่เพิ่งติ๊ก (เจ้าของทัก 4 ธ.ค. 2026 "ตอนกดค้างชอบกระตุก ๆ") แยกแล้วหน้าต่างของปุ่มกลมขนาดคงที่ตลอดตอนย่อ
     */
    private TextView chip;
    private WindowManager.LayoutParams chipLp;
    private boolean chipAdded;
    private Drawable chipBgGreen, chipBgGold;
    /** เมืองที่จดไว้ล่าสุดว่าปุ่มลอยถืออยู่ ใช้ข้ามการเขียนซ้ำ */
    private String savedOverlayCity;
    /** ภาษาที่ใช้สร้างหน้าต่างชุดนี้ ผู้ใช้เปลี่ยนภาษาในแอป = สร้างหน้าต่างใหม่ทั้งชุด (ป้ายบนปุ่มถูกเขียนตอนสร้าง) */
    private int builtLang = -1;
    private TextView vBadge, vScene, vGuide, vInfo, vSum, vLock, bPrev, bNext, bToggle;
    private Ui.Readout readout;
    /** แถวสลับโหมด จุดปริศนา กับ ของสะสม (ซ่อนเมื่อเมืองนั้นไม่มีจุดของสะสม) */
    private LinearLayout modeRow;
    private TextView mExplore, mCollect;
    /** แถบหัวของแผ่นเล็ก (ป้ายชนิดจุด ชื่อฉาก ปุ่ม ? ปุ่มย่อ): ลาก = ย้าย · แตะ = ย่อ */
    private LinearLayout headRow;
    /** ปุ่ม ? ในแถบหัว: โผล่เฉพาะจุดที่มีรายละเอียดให้อ่านเพิ่ม แตะ = เปิดหน้าต่างรายละเอียด */
    private TextView bHelp;
    /** เนื้อหาปกติของแผ่นเล็ก (ซ่อนตอนเปิดแป้นเลือกลำดับจุด) */
    private LinearLayout bodyBox;
    /**
     * ปุ่มบอกลำดับของจุดที่ดูอยู่ แตะ = เปิดแป้นตัวเลขพิมพ์ลำดับที่จะไปดู
     * เจ้าของสั่ง 4 ธ.ค. 2026: "ระบุลำดับกล่องได้ด้วยว่าจะดูกล่องที่เท่าไหร่ จากทั้งหมดที่ไม่ได้ lock ไว้"
     * ใช้แป้นของตัวเอง ไม่ใช้แป้นพิมพ์ของระบบ: หน้าต่างลอยนี้ตั้งใจไม่รับโฟกัส (เกมข้างหลังยังรับปุ่มได้) และแป้นของระบบจะบังเกมครึ่งจอ
     */
    private TextView bPos;
    private LinearLayout padBox;
    private TextView padNum, padOf, padMsg;
    private final StringBuilder padText = new StringBuilder();
    private boolean padOpen;
    /** ปุ่ม ปิดปุ่มลอย ในแผ่นเล็ก ต้องแตะสองครั้ง (ครั้งที่สองภายใน CLOSE_CONFIRM_MS) ถึงจะปิดจริง */
    private TextView bClose;
    private boolean closeArmed;
    private static final long CLOSE_CONFIRM_MS = 4000;
    private final Runnable disarmClose = new Runnable() {
        public void run() {
            armClose(false);
        }
    };
    /** หน้าต่างรายละเอียดของจุด (เปิดจากเครื่องหมาย ?) เต็มจอ พื้นหลังมืดโปร่ง แตะนอกการ์ด = ปิด */
    private FrameLayout detail;
    /** คีย์ของจุดที่หน้าต่างรายละเอียดกำลังโชว์ จุดที่ดูอยู่เปลี่ยนเป็นจุดอื่น = ปิดหน้าต่าง (ไม่ให้ค้างเนื้อหาของจุดเก่า) */
    private String detailKey;
    /** รัศมีรอบจุดกลางของตำแหน่งปุ่มกลม ที่แตะตอนแผ่นเล็กกางอยู่แล้วนับเป็น "แตะซ้ำที่เดิม" = ย่อ */
    private static final int TOGGLE_ZONE_DP = 24;
    private int bubbleX, bubbleY;
    /**
     * ตำแหน่งปุ่มกลมเป็นสัดส่วนของจอ (0 ถึง 1) หมุนจอแล้วยังอยู่ที่เดิมโดยเทียบกับขอบ
     * ตั้งต้นมุมซ้ายบนสุด: ลองทับเกมจริง 3 ธ.ค. 2026 กลางบนทับแถวเมนูของเกม ขวาบนทับแผนที่ย่อ ขวาล่างทับปุ่มสกิล
     * เจ้าของลากไปวางมุมซ้ายบนเอง จึงใช้ตำแหน่งนั้นเป็นค่าตั้งต้น
     */
    private float fx, fy;
    private boolean collapsed = true;
    /** เวลาที่เริ่มกดค้าง (0 = ไม่ได้กดค้างอยู่) */
    private long holdStart;
    /** การกดครั้งนี้ครบเวลากดค้างไปแล้ว ปล่อยนิ้วต้องไม่นับเป็นการแตะ */
    private boolean holdFired;
    /** กำลังโชว์เครื่องหมายถูกหลังกดค้างเก็บ (ยังไม่ได้เลื่อนไปจุดถัดไป) กับคีย์ของจุดที่เพิ่งเก็บ */
    private boolean flashing;
    private String flashKey;
    private final Runnable endFlash = new Runnable() {
        public void run() {
            finishFlash();
        }
    };

    private final Runnable onChange = new Runnable() {
        public void run() {
            render();
        }
    };
    private final Runnable hideSummary = new Runnable() {
        public void run() {
            hideChip();
        }
    };
    private final Runnable replace = new Runnable() {
        public void run() {
            place(false);
        }
    };

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        store = Store.get(this);
        startInForeground();
        if (!Settings.canDrawOverlays(this) || !ensureWalker()) {
            stopSelf();
            return;
        }
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        build();
        store.listen(onChange);
        render();
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        if (i != null && ACTION_STOP.equals(i.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        cancelHold();
        if (store != null) store.unlisten(onChange);
        removeWindows();
        super.onDestroy();
    }

    /** ถอดหน้าต่างทั้งหมดของปุ่มลอย (ตอนปิดบริการ หรือก่อนสร้างใหม่เมื่อผู้ใช้เปลี่ยนภาษา) */
    private void removeWindows() {
        closeDetail();
        if (wm == null) return;
        if (chipAdded) {
            try {
                wm.removeView(chip);
            } catch (RuntimeException ignored) {
                // หน้าต่างของป้ายถูกถอดไปก่อนแล้ว
            }
            chipAdded = false;
        }
        if (rootView != null) {
            try {
                wm.removeView(rootView);
            } catch (RuntimeException ignored) {
                // หน้าต่างถูกถอดไปก่อนแล้ว
            }
            rootView = null;
        }
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (rootView == null) return;
        closeDetail(); // ขนาดการ์ดคิดจากจอก่อนหมุน
        // หมุนจอแล้วตำแหน่งเดิมอาจหลุดขอบ
        rootView.post(replace);
    }

    /** ระบบปิดแอปไปแล้วเปิดบริการนี้ขึ้นมาใหม่เอง ต้องโหลดเมืองล่าสุดกลับมาเอง */
    private boolean ensureWalker() {
        if (store.walker != null) return true;
        String last = store.prefs.getString("overlayCity", null);
        if (last == null) last = store.lastCity();
        if (last == null) return false;
        CityData c = store.loadLocal(last);
        if (c == null) return false;
        store.openWalker(c);
        return true;
    }

    private void startInForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, L.t("ปุ่มลอย", "Floating bubble", "悬浮球"), NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        int immutable = Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0;
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), immutable);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, OverlayService.class).setAction(ACTION_STOP), immutable);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(L.t("ปุ่มลอย JomyutChest ทำงานอยู่", "JomyutChest bubble is running", "JomyutChest 悬浮球运行中"))
                .setContentText(L.t("แตะเพื่อกลับเข้าแอป", "Tap to return to the app", "点击返回应用")).setContentIntent(open).setOngoing(true)
                .addAction(new Notification.Action.Builder(null, L.t("ปิดปุ่มลอย", "Close bubble", "关闭悬浮球"), stop).build());
        Notification n = b.build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);
    }

    private static int windowType() {
        return Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
    }

    // ───────── สร้างหน้าต่าง ─────────

    private void build() {
        builtLang = L.get();
        int type = windowType();
        lp = new WindowManager.LayoutParams(WRAP, WRAP, type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.setTitle("JomyutChestBubble"); // ชื่อหน้าต่าง ไว้แยกจากหน้าต่างของป้ายตอนดู dumpsys
        fx = store.prefs.getFloat("ovFx", 0f);
        fy = store.prefs.getFloat("ovFy", 0.015f);
        Point first = new Point();
        wm.getDefaultDisplay().getRealSize(first);
        lp.x = bubbleX = Math.round(fx * (first.x - Ui.dp(this, BUBBLE_DP)));
        lp.y = bubbleY = Math.round(fy * (first.y - Ui.dp(this, BUBBLE_DP)));

        rootView = new Root(this);
        int g6 = Ui.dp(this, 6), g8 = Ui.dp(this, 8), g12 = Ui.dp(this, 12);

        // ── ตอนย่อ: ปุ่มกลม กับป้ายสรุปที่ลอยขึ้นข้างปุ่ม (ซ้ายหรือขวา แล้วแต่ข้างไหนมีที่) ──
        mini = Ui.row(this);
        chip = summaryChip();
        chipLp = new WindowManager.LayoutParams(WRAP, WRAP, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
        chipLp.gravity = Gravity.TOP | Gravity.START;
        chipLp.setTitle("JomyutChestChip");
        bubble = new BubbleView(this);
        int s = Ui.dp(this, BUBBLE_DP);
        mini.addView(bubble, Ui.lp(s, s, 0));
        bubble.setOnTouchListener(new BubbleTouch());

        // ── แผ่นเล็กที่กางออกเมื่อแตะปุ่ม ──
        panel = Ui.col(this);
        panel.setBackground(Ui.box(this, 0xF4090D13, 16, Ui.tint(Ui.ACCENT, 0x66)));
        panel.setPadding(g12, Ui.dp(this, 10), g12, g12);
        panel.setMinimumWidth(Ui.dp(this, 284));

        LinearLayout head = Ui.row(this);
        headRow = head;
        // แถบหัวสูงพอให้วงแตะซ้ำที่เดิม (รัศมี TOGGLE_ZONE_DP รอบจุดกลางของปุ่มกลม = 40dp จากมุม) อยู่ในแถบนี้ทั้งวง ไม่ล้นไปทับปุ่มสลับโหมดแถวถัดไป
        // ปุ่มกลม 80dp: วงกินถึง 64dp จากขอบบน แถบหัวจบที่ 10 + 48 = 58 แถวถัดไปเริ่มที่ 66 (ปุ่มกลม 66dp เดิมใช้ 40)
        head.setMinimumHeight(Ui.dp(this, 48));
        vBadge = Ui.text(this, "", 12, Ui.TEXT, true);
        vBadge.setPadding(Ui.dp(this, 9), Ui.dp(this, 3), Ui.dp(this, 9), Ui.dp(this, 3));
        head.addView(vBadge);
        vScene = Ui.text(this, "", 12, Ui.GOLD, false);
        vScene.setSingleLine(true);
        vScene.setEllipsize(TextUtils.TruncateAt.END);
        head.addView(vScene, Ui.lpMargin(0, WRAP, 1, g8, 0, g8, 0));
        // ปุ่ม ? อ่านรายละเอียดของจุด (เจ้าของสั่ง 4 ธ.ค. 2026 "ตอนย่อแบบกรอบสี่เหลี่ยมเล็ก ๆ ก็ให้มีเครื่องหมาย ? กดแล้วอ่านรายละเอียดเพิ่มเติม")
        bHelp = Ui.text(this, "?", 15, Ui.ON_ACCENT, true);
        bHelp.setGravity(Gravity.CENTER);
        bHelp.setIncludeFontPadding(false);
        bHelp.setBackground(Ui.pressable(this, Ui.ACCENT, 14, 0));
        bHelp.setContentDescription(L.t("อ่านรายละเอียดของจุดนี้", "Read this point's details", "查看此点详情"));
        bHelp.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showDetail();
            }
        });
        head.addView(bHelp, Ui.lpMargin(Ui.dp(this, 30), Ui.dp(this, 28), 0, 0, 0, g6, 0));
        head.addView(chip(L.t("ย่อ", "Minimize", "收起"), new View.OnClickListener() {
            public void onClick(View v) {
                setCollapsed(true);
            }
        }));
        panel.addView(head);

        bodyBox = Ui.col(this);
        panel.addView(bodyBox, Ui.lp(MATCH, WRAP, 0));

        // สลับโหมด: จุดปริศนา กับ จุดเก็บของสะสมประจำแมพ (เจ้าของสั่ง 4 ธ.ค. 2026 ให้เลือกได้ตามแผนที่)
        modeRow = Ui.row(this);
        mExplore = chip(modeExplore(), new View.OnClickListener() {
            public void onClick(View v) {
                store.setMode(Store.MODE_EXPLORE);
            }
        });
        mCollect = chip(modeCollect(), new View.OnClickListener() {
            public void onClick(View v) {
                store.setMode(Store.MODE_COLLECT);
            }
        });
        modeRow.addView(mExplore);
        modeRow.addView(mCollect, Ui.lpMargin(WRAP, WRAP, 0, g6, 0, 0, 0));
        bodyBox.addView(modeRow, Ui.lpMargin(WRAP, WRAP, 0, 0, g8, 0, 0));

        // ตัวเลขพิกัด: ใหญ่ขึ้นจาก 24 เป็น 31 ป้าย X Y สูง ใหญ่ขึ้นและอยู่กลางช่อง (เจ้าของสั่ง 4 ธ.ค. 2026 "ขยายขนาด X Y สูง ให้เห็นชัดหน่อย")
        readout = new Ui.Readout(this, 31, 13);
        bodyBox.addView(readout, Ui.lpMargin(MATCH, WRAP, 0, 0, g8, 0, 0));

        vGuide = Ui.text(this, "", 12, Ui.SUB, false);
        bodyBox.addView(vGuide, Ui.lpMargin(WRAP, WRAP, 0, 0, g8, 0, 0));

        // ชื่อกับวิธีทำแบบย่อ 2 บรรทัด อ่านเต็มพร้อมภาพประกอบได้จากปุ่ม ? (แตะข้อความนี้ก็เปิดหน้าต่างเดียวกัน)
        vInfo = Ui.text(this, "", 13, Ui.SOFT, false);
        vInfo.setMaxLines(2);
        vInfo.setEllipsize(TextUtils.TruncateAt.END);
        vInfo.setMaxWidth(Ui.dp(this, 300));
        vInfo.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showDetail();
            }
        });
        bodyBox.addView(vInfo, Ui.lpMargin(WRAP, WRAP, 0, 0, Ui.dp(this, 4), 0, 0));

        LinearLayout btns = Ui.row(this);
        // ลูกศรซ้ายขวา = เลื่อนดูจุดก่อนหน้ากับถัดไป ไม่แตะเครื่องหมาย · ปุ่มกลาง = เก็บแล้ว กดซ้ำ = ยังไม่เก็บ
        bPrev = small("‹", false);
        bNext = small("›", false);
        bToggle = small(L.t("เก็บแล้ว", "Collected", "已收集"), true);
        for (TextView t : new TextView[] {bPrev, bNext}) {
            t.setTextSize(22);
            t.setIncludeFontPadding(false);
            t.setPadding(Ui.dp(this, 18), Ui.dp(this, 5), Ui.dp(this, 18), Ui.dp(this, 9));
        }
        bPrev.setContentDescription(L.t("จุดก่อนหน้า", "Previous point", "上一个点"));
        bNext.setContentDescription(L.t("จุดถัดไป", "Next point", "下一个点"));
        bPrev.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (store.walker != null && store.walker.step(-1)) store.changed();
            }
        });
        bNext.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (store.walker != null && store.walker.step(1)) store.changed();
            }
        });
        bToggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Walker w = store.walker;
                if (w == null || w.current() == null) return;
                w.toggleCurrent();
                store.changed();
            }
        });
        btns.addView(bPrev);
        btns.addView(bToggle, Ui.lpMargin(0, WRAP, 1, g6, 0, g6, 0));
        btns.addView(bNext);
        bodyBox.addView(btns, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 10), 0, 0));

        // แถวลำดับจุด: ปุ่มบอกว่าดูอยู่จุดที่เท่าไหร่จากทั้งหมดที่เห็น (แตะ = พิมพ์ลำดับที่จะไป) กับสรุปเก็บแล้ว เหลือ
        LinearLayout posRow = Ui.row(this);
        bPos = Ui.text(this, "", 12, Ui.ACCENT, true);
        bPos.setSingleLine(true);
        bPos.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        bPos.setBackground(Ui.pressable(this, Ui.tint(Ui.ACCENT, 0x1C), 10, Ui.tint(Ui.ACCENT, 0xAA)));
        bPos.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openPad();
            }
        });
        posRow.addView(bPos);
        vSum = Ui.text(this, "", 12, Ui.GREEN, false);
        vSum.setSingleLine(true);
        vSum.setEllipsize(TextUtils.TruncateAt.END);
        posRow.addView(vSum, Ui.lpMargin(0, WRAP, 1, g8, 0, 0, 0));
        bodyBox.addView(posRow, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 10), 0, 0));

        // ข้อมูลกล่องล็อกไว้กี่จุด (เจ้าของสั่ง 4 ธ.ค. 2026 "ต้องแสดงด้วยว่าข้อมูลกล่อง lock ไว้กี่กล่อง") โชว์ตลอดเมื่อบัญชีนี้ยังเห็นไม่ครบ
        vLock = Ui.text(this, "", 12, Ui.GOLD, false);
        vLock.setSingleLine(true);
        vLock.setMaxWidth(Ui.dp(this, 300));
        bodyBox.addView(vLock, Ui.lpMargin(WRAP, WRAP, 0, 0, Ui.dp(this, 5), 0, 0));

        // แถวท้าย: ทางไปหน้ารายการ กลับเข้าแอป และปิดปุ่มลอย
        LinearLayout foot = Ui.row(this);
        foot.addView(chip(L.t("ดูหลายจุด", "All points", "全部点位"), new View.OnClickListener() {
            public void onClick(View v) {
                openApp("list");
            }
        }));
        foot.addView(chip(L.t("เปิดแอป", "Open app", "打开应用"), new View.OnClickListener() {
            public void onClick(View v) {
                openApp(null);
            }
        }), Ui.lpMargin(WRAP, WRAP, 0, g6, 0, 0, 0));
        foot.addView(new View(this), Ui.lp(0, 1, 1));
        bClose = chip(closeLabel(false), new View.OnClickListener() {
            public void onClick(View v) {
                // ถามยืนยันก่อนปิด (เจ้าของสั่ง 4 ธ.ค. 2026 กันมือโดนแล้วปุ่มลอยหาย): แตะครั้งแรกปุ่มเปลี่ยนเป็นคำถาม
                // แตะซ้ำภายใน CLOSE_CONFIRM_MS = ปิดจริง ไม่แตะ = กลับเป็นปุ่มเดิมเอง
                if (closeArmed) {
                    stopSelf();
                    return;
                }
                armClose(true);
                handler.removeCallbacks(disarmClose);
                handler.postDelayed(disarmClose, CLOSE_CONFIRM_MS);
            }
        });
        foot.addView(bClose, Ui.lpMargin(WRAP, WRAP, 0, g6, 0, 0, 0));
        bodyBox.addView(foot, Ui.lpMargin(MATCH, WRAP, 0, 0, g8, 0, 0));

        buildPad();

        Drag drag = new Drag();
        head.setOnTouchListener(drag);
        readout.setOnTouchListener(drag);
        vGuide.setOnTouchListener(drag);

        closeArmed = false;
        padOpen = false;
        rootView.addView(panel, new FrameLayout.LayoutParams(WRAP, WRAP));
        rootView.addView(mini, new FrameLayout.LayoutParams(WRAP, WRAP));
        applyCollapsed();
        wm.addView(rootView, lp);
        rootView.post(replace);
    }

    private static String modeExplore() {
        return L.t("จุดปริศนา", "Exploration", "探索点");
    }

    private static String modeCollect() {
        return L.t("ของสะสม", "Collectibles", "收集品");
    }

    private static String closeLabel(boolean armed) {
        return armed ? L.t("ยืนยันปิด?", "Confirm close?", "确认关闭？") : L.t("ปิดปุ่มลอย", "Close bubble", "关闭悬浮球");
    }

    /** แป้นตัวเลขของแผ่นเล็ก สำหรับพิมพ์ลำดับจุดที่จะไปดู (ซ่อนไว้จนกดปุ่มลำดับจุด) */
    private void buildPad() {
        int g6 = Ui.dp(this, 6);
        padBox = Ui.col(this);
        padBox.setVisibility(View.GONE);
        LinearLayout top = Ui.row(this);
        top.addView(Ui.text(this, L.t("ไปจุดที่", "Go to point", "跳到第"), 13, Ui.SUB, false));
        padNum = Ui.number(this, 26, Ui.ACCENT);
        padNum.setGravity(Gravity.CENTER);
        padNum.setMinWidth(Ui.dp(this, 76));
        padNum.setBackground(Ui.box(this, Ui.CARD_HI, 10, Ui.tint(Ui.ACCENT, 0xAA)));
        padNum.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
        top.addView(padNum, Ui.lpMargin(WRAP, WRAP, 0, Ui.dp(this, 8), 0, Ui.dp(this, 8), 0));
        padOf = Ui.text(this, "", 13, Ui.SUB, false);
        top.addView(padOf, Ui.lp(0, WRAP, 1));
        top.addView(chip(L.t("ยกเลิก", "Cancel", "取消"), new View.OnClickListener() {
            public void onClick(View v) {
                closePad();
            }
        }));
        padBox.addView(top, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 8), 0, 0));
        padMsg = Ui.text(this, "", 12, Ui.SUB, false);
        padBox.addView(padMsg, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 6), 0, 0));
        String go = L.t("ไป", "Go", "前往");
        String[][] keys = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"⌫", "0", go}};
        for (String[] rowKeys : keys) {
            LinearLayout row = Ui.row(this);
            for (int i = 0; i < 3; i++) {
                final String k = rowKeys[i];
                final boolean isGo = k.equals(go), isDel = k.equals("⌫");
                TextView b = Ui.button(this, k, isGo);
                b.setTextSize(isGo ? 15 : 18);
                b.setMinWidth(0);
                b.setIncludeFontPadding(false);
                b.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
                if (isDel) b.setContentDescription(L.t("ลบตัวท้าย", "Delete last digit", "删除一位"));
                b.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        if (isGo) padGo();
                        else if (isDel) padKey(null);
                        else padKey(k);
                    }
                });
                row.addView(b, Ui.lpMargin(0, WRAP, 1, i == 0 ? 0 : g6, 0, 0, 0));
            }
            padBox.addView(row, Ui.lpMargin(MATCH, WRAP, 0, 0, g6, 0, 0));
        }
        panel.addView(padBox, Ui.lp(MATCH, WRAP, 0));
    }

    private void openPad() {
        Walker w = store.walker;
        if (w == null || w.count() <= 0 || collapsed) return;
        padOpen = true;
        padText.setLength(0);
        bodyBox.setVisibility(View.GONE);
        padBox.setVisibility(View.VISIBLE);
        renderPad(null);
        rootView.post(replace);
    }

    private void closePad() {
        if (!padOpen) return;
        padOpen = false;
        padBox.setVisibility(View.GONE);
        bodyBox.setVisibility(View.VISIBLE);
        rootView.post(replace);
    }

    /** digit = ตัวเลขที่กด หรือ null = ลบตัวท้าย */
    private void padKey(String digit) {
        if (digit == null) {
            if (padText.length() > 0) padText.setLength(padText.length() - 1);
        } else if (padText.length() < PAD_MAX_DIGITS && !(padText.length() == 0 && digit.equals("0"))) {
            padText.append(digit);
        }
        renderPad(null);
    }

    private void padGo() {
        Walker w = store.walker;
        if (w == null) return;
        int n = 0;
        try {
            if (padText.length() > 0) n = Integer.parseInt(padText.toString());
        } catch (NumberFormatException e) {
            n = 0;
        }
        if (!w.goToPosition(n)) {
            renderPad(L.f("พิมพ์เลข 1 ถึง %d", "Enter a number from 1 to %d", "请输入 1 到 %d", w.count()));
            return;
        }
        closePad();
        store.changed();
    }

    private void renderPad(String error) {
        Walker w = store.walker;
        int n = w == null ? 0 : w.count();
        padNum.setText(padText.length() == 0 ? " " : padText.toString());
        padOf.setText(L.f("จาก %d", "of %d", "/ %d", n));
        if (error != null) {
            padMsg.setTextColor(Ui.RED);
            padMsg.setText(error);
        } else {
            padMsg.setTextColor(Ui.SUB);
            padMsg.setText(w != null && w.hasLock()
                    ? L.f("จุดที่บัญชีนี้เห็น %d จุด  %s", "%d points visible to this account  %s", "此账号可见 %d 个点  %s", n, Ui.lockLine(w.city.hidden))
                    : L.f("ทั้งหมด %d จุด", "%d points in total", "共 %d 个点", n));
        }
    }

    private TextView summaryChip() {
        TextView t = Ui.text(this, "", 13, Ui.TEXT, true);
        t.setBackground(Ui.box(this, 0xF20B2318, 12, Ui.GREEN));
        t.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 12), Ui.dp(this, 7));
        t.setLineSpacing(0, 1.1f);
        return t;
    }

    private TextView chip(String label, View.OnClickListener l) {
        TextView t = Ui.text(this, label, 12, Ui.SUB, false);
        t.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        t.setBackground(Ui.pressable(this, 0x00000000, 10, Ui.LINE));
        t.setOnClickListener(l);
        return t;
    }

    private TextView small(String label, boolean primary) {
        TextView t = Ui.button(this, label, primary);
        t.setTextSize(14);
        t.setMinWidth(0);
        t.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        return t;
    }

    private void openApp(String screen) {
        setCollapsed(true);
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (screen != null) i.putExtra(EXTRA_OPEN, screen);
        startActivity(i);
    }

    private void applyCollapsed() {
        panel.setVisibility(collapsed ? View.GONE : View.VISIBLE);
        mini.setVisibility(collapsed ? View.VISIBLE : View.GONE);
    }

    /** ปุ่ม ปิดปุ่มลอย: on = กำลังรอแตะยืนยัน (ปุ่มเป็นสีแดง ข้อความ ยืนยันปิด?) */
    private void armClose(boolean on) {
        closeArmed = on;
        if (bClose == null) return;
        bClose.setText(closeLabel(on));
        bClose.setTextColor(on ? Ui.RED : Ui.SUB);
        bClose.setBackground(Ui.pressable(this, on ? Ui.tint(Ui.RED, 0x26) : 0x00000000, 10, on ? Ui.RED : Ui.LINE));
    }

    private void setCollapsed(boolean c) {
        if (collapsed == c) return;
        finishFlash();
        collapsed = c;
        if (closeArmed) {
            // ย่อหรือกางใหม่ = ยกเลิกคำถามยืนยันที่ค้างอยู่
            handler.removeCallbacks(disarmClose);
            armClose(false);
        }
        if (c && padOpen) {
            // ย่อ = ปิดแป้นเลือกลำดับจุดไปด้วย กางครั้งหน้าเจอหน้าปกติ
            padOpen = false;
            padBox.setVisibility(View.GONE);
            bodyBox.setVisibility(View.VISIBLE);
        }
        if (!c) {
            hideChip();
            render();
        }
        applyCollapsed();
        // ขนาดหน้าต่างเปลี่ยนหลังวัดรอบถัดไป จึงค่อยจัดตำแหน่ง
        rootView.post(replace);
    }

    // ───────── หน้าต่างรายละเอียดของจุด ─────────

    /**
     * เปิดหน้าต่างรายละเอียดของจุดที่ดูอยู่ (วิธีทำเต็ม กับภาพประกอบถ้ามี) เป็นหน้าต่างลอยของตัวเอง ทับทั้งจอ
     * พื้นหลังมืดโปร่ง แตะนอกการ์ด หรือกดปิด = ปิด กลับไปเล่นเกมต่อได้ทันที จุดที่ไม่มีรายละเอียดเพิ่ม = ไม่ทำอะไร
     */
    private void showDetail() {
        finishFlash();
        Walker w = store.walker;
        Pt p = w == null ? null : w.current();
        if (p == null || !p.more || wm == null) return;
        closeDetail();
        Point sz = new Point();
        wm.getDefaultDisplay().getRealSize(sz);
        int m = Ui.dp(this, 14);
        int width = Math.min(sz.x - 2 * m, Ui.dp(this, 520));
        final FrameLayout scrim = new FrameLayout(this);
        scrim.setBackgroundColor(0xB3000000);
        Runnable close = new Runnable() {
            public void run() {
                closeDetail();
            }
        };
        scrim.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                closeDetail();
            }
        });
        View card = DetailSheet.build(this, p, w.currentDone(), Ui.sceneText(w), width, sz.y - 2 * m, close);
        scrim.addView(card, new FrameLayout.LayoutParams(width, WRAP, Gravity.CENTER));
        WindowManager.LayoutParams dl = new WindowManager.LayoutParams(MATCH, MATCH, windowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        dl.setTitle("JomyutChestDetail");
        try {
            wm.addView(scrim, dl);
            detail = scrim;
            detailKey = p.key;
        } catch (RuntimeException ignored) {
            // เพิ่มหน้าต่างไม่ได้ (สิทธิ์แสดงทับถูกถอนกลางทาง) ไม่มีหน้าต่างรายละเอียดก็ยังใช้ปุ่มลอยได้
        }
    }

    private void closeDetail() {
        if (detail == null) return;
        try {
            wm.removeView(detail);
        } catch (RuntimeException ignored) {
            // ถูกถอดไปก่อนแล้ว
        }
        detail = null;
        detailKey = null;
    }

    /** ป้ายสรุปลอยข้างปุ่มกลม หายเองในไม่กี่วินาที */
    private void showSummary(String text) {
        showChip(text, Ui.GREEN, 0xF20B2318, SUMMARY_MS);
    }

    /**
     * ป้ายตอนมาถึงช่องล็อก: กรอบข้อความเล็ก ๆ ข้างปุ่มกลม แบบเดียวกับป้ายสรุป แต่กรอบสีทอง
     * เจ้าของสั่ง 4 ธ.ค. 2026: "ถ้าย่ออยู่ ให้แสดงกรอบข้อความเล็ก ๆ แบบตอนแสดงภาพรวมเก็บไปกี่กล่อง"
     */
    private void showLockChip() {
        Walker w = store.walker;
        showChip(Ui.lockTitle() + "\n" + Ui.lockWho() + (w == null ? "" : "\n" + Ui.lockLine(w.city.hidden)), Ui.GOLD, 0xF2231B08, LOCK_CHIP_MS);
    }

    private void showChip(String text, int stroke, int fill, long ms) {
        if (!collapsed) return;
        Point sz = new Point();
        wm.getDefaultDisplay().getRealSize(sz);
        int bs = Ui.dp(this, BUBBLE_DP), gap = Ui.dp(this, 6);
        // วางข้างที่มีที่ว่างมากกว่า จำกัดความกว้างไม่ให้ล้นจอ (ข้อความยาวจะขึ้นบรรทัดใหม่เอง)
        int roomRight = sz.x - (bubbleX + bs + gap), roomLeft = bubbleX - gap;
        boolean right = roomRight >= roomLeft;
        int room = Math.max(Ui.dp(this, 120), (right ? roomRight : roomLeft) - gap);
        boolean gold = stroke == Ui.GOLD;
        if (gold && chipBgGold == null) chipBgGold = Ui.box(this, fill, 12, stroke);
        if (!gold && chipBgGreen == null) chipBgGreen = Ui.box(this, fill, 12, stroke);
        chip.setMaxWidth(room);
        chip.setText(text);
        chip.setBackground(gold ? chipBgGold : chipBgGreen);
        chip.measure(View.MeasureSpec.makeMeasureSpec(room, View.MeasureSpec.AT_MOST), View.MeasureSpec.UNSPECIFIED);
        chipLp.x = right ? bubbleX + bs + gap : Math.max(0, bubbleX - gap - chip.getMeasuredWidth());
        chipLp.y = Math.max(0, bubbleY + (bs - chip.getMeasuredHeight()) / 2);
        try {
            if (!chipAdded) {
                wm.addView(chip, chipLp);
                chipAdded = true;
            } else {
                chip.setVisibility(View.VISIBLE);
                wm.updateViewLayout(chip, chipLp);
            }
        } catch (RuntimeException ignored) {
            // เพิ่มหน้าต่างของป้ายไม่ได้ ไม่มีป้ายก็ยังใช้งานได้
        }
        handler.removeCallbacks(hideSummary);
        handler.postDelayed(hideSummary, ms);
    }

    private void hideChip() {
        handler.removeCallbacks(hideSummary);
        if (chipAdded && chip.getVisibility() != View.GONE) chip.setVisibility(View.GONE);
    }

    /**
     * วางหน้าต่าง: ปุ่มกลมอยู่ที่ตำแหน่งที่ผู้ใช้ลากไว้เสมอ (ป้ายสรุปโผล่ข้างซ้ายก็ไม่ทำให้ปุ่มขยับ)
     * แผ่นเล็กกางจากตำแหน่งเดียวกันแต่ถูกดันให้อยู่ในจอ
     * fromDrag = ผู้ใช้เพิ่งลาก ให้ถือตำแหน่งปัจจุบันเป็นตำแหน่งของปุ่มกลมด้วย
     */
    private void place(boolean fromDrag) {
        if (rootView == null) return;
        Point sz = new Point();
        wm.getDefaultDisplay().getRealSize(sz);
        int bs = Ui.dp(this, BUBBLE_DP);
        int roomX = Math.max(1, sz.x - bs), roomY = Math.max(1, sz.y - bs);
        if (fromDrag) {
            bubbleX = Math.max(0, Math.min(lp.x, roomX));
            bubbleY = Math.max(0, Math.min(lp.y, roomY));
            fx = (float) bubbleX / roomX;
            fy = (float) bubbleY / roomY;
            store.prefs.edit().putFloat("ovFx", fx).putFloat("ovFy", fy).apply();
        } else {
            bubbleX = Math.round(fx * roomX);
            bubbleY = Math.round(fy * roomY);
        }
        if (collapsed) {
            lp.x = bubbleX;
            lp.y = bubbleY;
        } else {
            int w = Math.max(bs, rootView.getWidth()), h = Math.max(bs, rootView.getHeight());
            lp.x = Math.max(0, Math.min(bubbleX, sz.x - w));
            lp.y = Math.max(0, Math.min(bubbleY, sz.y - h));
        }
        try {
            wm.updateViewLayout(rootView, lp);
        } catch (RuntimeException ignored) {
            // หน้าต่างยังไม่ถูกแนบ
        }
    }

    // ───────── กดค้างที่ปุ่มกลม ─────────

    /**
     * จับเวลากดค้างจากนาฬิกาของเครื่องเอง วาดเส้นวิ่งทีละเฟรมเฉพาะระหว่างกด
     *
     * 🔴 ห้ามใช้ ValueAnimator จับเวลา: ระบบคูณเวลาของ animator ด้วยค่า "ความเร็วแอนิเมชัน" ของเครื่อง
     *    อีมูเลเตอร์ของเจ้าของตั้งไว้ 0.5 เท่า กดค้างเลยครบใน 1.5 วินาที (ทดสอบเจอ 3 ธ.ค. 2026)
     *    เครื่องที่ปิดแอนิเมชัน (0 เท่า) จะกลายเป็นแตะปุ๊บติ๊กปั๊บ
     */
    private final Runnable holdTick = new Runnable() {
        public void run() {
            if (holdStart == 0) return;
            long dt = SystemClock.uptimeMillis() - holdStart;
            if (dt >= HOLD_MS) {
                holdComplete();
                return;
            }
            // แตะสั้น ๆ ไม่ต้องเห็นเส้นแวบ: เริ่มวาดหลัง 150 มิลลิวินาที
            bubble.setHold(dt <= HOLD_SHOW_MS ? 0f : (float) (dt - HOLD_SHOW_MS) / (HOLD_MS - HOLD_SHOW_MS));
            bubble.postOnAnimation(this);
        }
    };

    private void startHold() {
        cancelHold();
        holdStart = SystemClock.uptimeMillis();
        bubble.postOnAnimation(holdTick);
    }

    private void cancelHold() {
        holdStart = 0;
        if (bubble != null) {
            bubble.removeCallbacks(holdTick);
            bubble.setHold(0f);
        }
    }

    /**
     * กดค้างครบเวลา: จุดที่โชว์ยังไม่เก็บ = ติ๊กเก็บแล้วเปลี่ยนไปจุดยังไม่เก็บถัดไปทันที ไม่รอปล่อยนิ้ว ไม่ค้างกรอบเขียว
     * (เจ้าของสั่ง 4 ธ.ค. 2026 "กดค้างครบ ปุ๊บ เปลี่ยนเลย") · จุดที่โชว์เก็บแล้ว (กรอบเขียว) = เอาติ๊กออก จุดไม่ขยับ
     */
    private void holdComplete() {
        holdStart = 0;
        holdFired = true;
        bubble.setHold(0f);
        Walker w = store.walker;
        if (w == null) return;
        bubble.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (w.atLock()) {
            // กดค้างที่หีบติดกุญแจ: ไม่มีอะไรให้ติ๊ก บอกซ้ำว่าล็อกสำหรับใคร
            showLockChip();
            return;
        }
        if (w.current() == null) return;
        if (w.currentDone()) {
            w.toggleCurrent();
            store.changed();
            showSummary(L.f("กลับเป็นยังไม่เก็บ\nเก็บแล้ว %d เหลือ %d", "Marked not collected\nCollected %d, %d left", "已改为未收集\n已收集 %d 剩余 %d",
                    w.doneCount(), w.remaining()));
        } else {
            w.collect();
            // เครื่องหมายถูกกลางวงแป๊บหนึ่งให้รู้ว่าติ๊กแล้ว แล้วค่อยเปลี่ยนเป็นพิกัดจุดถัดไป (finishFlash)
            flashing = true;
            flashKey = w.curKey();
            bubble.showCheck();
            store.changed();
            showSummary(w.remaining() == 0
                    ? L.f("เก็บครบแล้ว %d จุด", "All %d points collected", "已全部收集 %d 个点", w.doneCount())
                    : L.f("เก็บแล้ว %d จาก %d\nเหลือ %d จุด", "Collected %d of %d\n%d left", "已收集 %d/%d\n剩余 %d 个点", w.doneCount(), w.count(), w.remaining()));
            handler.removeCallbacks(endFlash);
            handler.postDelayed(endFlash, CHECK_FLASH_MS);
        }
    }

    /**
     * จบช่วงโชว์เครื่องหมายถูก: ไปจุดยังไม่เก็บถัดไป (สุดทางที่บัญชีนี้เห็น = หีบเทาติดกุญแจพร้อมป้ายบอกว่าล็อก)
     * เรียกก่อนเวลาได้ ถ้าผู้ใช้แตะปุ่มอีกครั้งหรือกางแผ่นเล็กระหว่างนั้น · จุดที่ดูอยู่ถูกเปลี่ยนไปแล้วจากที่อื่น = ไม่ขยับ
     */
    private void finishFlash() {
        if (!flashing) return;
        flashing = false;
        handler.removeCallbacks(endFlash);
        Walker w = store.walker;
        String key = flashKey;
        flashKey = null;
        if (w != null && key != null && key.equals(w.curKey()) && w.currentDone()) w.nextTodo();
        store.changed();
        if (w != null && w.atLock()) showLockChip();
    }

    /** ปุ่มกลม: แตะ = กางแผ่นเล็ก (แตะที่ป้าย ? = เปิดรายละเอียด) · ลาก = ย้าย · กดค้าง 1.5 วินาที = ติ๊กเก็บ หรือเอาติ๊กออก */
    private final class BubbleTouch implements View.OnTouchListener {
        private float downX, downY, localX, localY;
        private int startX, startY;
        private long downAt;
        private boolean moved;
        private final int slop = ViewConfiguration.get(OverlayService.this).getScaledTouchSlop();

        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    localX = e.getX();
                    localY = e.getY();
                    downAt = SystemClock.uptimeMillis();
                    moved = false;
                    holdFired = false;
                    finishFlash();
                    startX = lp.x;
                    startY = lp.y;
                    // ช่องล็อกก็กดค้างได้: ครบเวลาแล้วขึ้นป้ายบอกว่าล็อกสำหรับใคร (ไม่มีเส้นวิ่ง เพราะไม่มีอะไรให้ติ๊ก)
                    if (store.walker != null && (store.walker.current() != null || store.walker.atLock())) startHold();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    if (!moved && Math.abs(dx) < slop && Math.abs(dy) < slop) return true;
                    if (!moved) {
                        moved = true;
                        cancelHold();
                        // ซ่อนป้ายสรุปก่อนลาก ให้ตำแหน่งหน้าต่างตรงกับตำแหน่งปุ่ม
                        hideChip();
                        startX = bubbleX;
                        startY = bubbleY;
                    }
                    lp.x = startX + Math.round(dx);
                    lp.y = startY + Math.round(dy);
                    try {
                        wm.updateViewLayout(rootView, lp);
                    } catch (RuntimeException ignored) {
                        // หน้าต่างถูกถอดระหว่างลาก
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    cancelHold();
                    if (moved) {
                        place(true);
                    } else if (!holdFired && e.getActionMasked() == MotionEvent.ACTION_UP
                            && SystemClock.uptimeMillis() - downAt <= TAP_MS) {
                        // แตะตรงป้าย ? ที่ขอบขวาบน = อ่านรายละเอียดของจุดนั้นเลย ไม่ต้องกางแผ่นเล็กก่อน
                        if (bubble.helpHit(localX, localY)) showDetail();
                        else setCollapsed(false);
                        return true;
                    }
                    return true;
                }
                default:
                    return false;
            }
        }
    }

    /**
     * หน้าต่างของปุ่มลอย: ตอนแผ่นเล็กกางอยู่ แตะตรงตำแหน่งที่ปุ่มกลมเคยอยู่ = ย่อ
     * เจ้าของสั่ง 4 ธ.ค. 2026: "ตอนกดตรงกลางกลม ๆ ถ้ากด 2 ครั้งตำแหน่งเดิม ควรจะเป็นย่อและขยาย"
     * ดักที่ตอนปล่อยนิ้ว (ไม่ใช่ตอนแตะลง) การลากจากจุดนั้นเพื่อย้ายแผ่นเล็กจึงยังทำได้
     * ปุ่มที่อยู่ใต้วงนี้พอดี (เกิดเมื่อวางปุ่มกลมไว้ขอบล่างหรือขอบขวา แผ่นเล็กถูกดันเข้าจอ) จะไม่ถูกกด ได้ย่อแทน
     * ยกเว้นปุ่ม ? ของแถบหัว: อยู่มุมขวาบนของแผ่น คนที่วางปุ่มกลมไว้ขอบขวาจะกดอ่านรายละเอียดไม่ได้เลยถ้าถูกดัก
     */
    private final class Root extends FrameLayout {
        private float downX, downY;
        private long downAt;
        private boolean inZone;
        private final int[] loc = new int[2];
        private final int slop = ViewConfiguration.get(OverlayService.this).getScaledTouchSlop();

        Root(android.content.Context c) {
            super(c);
        }

        private boolean onHelp(MotionEvent e) {
            if (bHelp == null || bHelp.getVisibility() != VISIBLE || !bHelp.isShown()) return false;
            bHelp.getLocationOnScreen(loc);
            float x = e.getRawX(), y = e.getRawY();
            return x >= loc[0] && x <= loc[0] + bHelp.getWidth() && y >= loc[1] && y <= loc[1] + bHelp.getHeight();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            if (collapsed) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    float half = Ui.dp(OverlayService.this, BUBBLE_DP) / 2f;
                    float dx = e.getX() - (bubbleX - lp.x + half), dy = e.getY() - (bubbleY - lp.y + half);
                    float r = Ui.dp(OverlayService.this, TOGGLE_ZONE_DP);
                    inZone = dx * dx + dy * dy <= r * r && !onHelp(e);
                    downX = e.getX();
                    downY = e.getY();
                    downAt = SystemClock.uptimeMillis();
                    return false;
                }
                case MotionEvent.ACTION_MOVE:
                    if (inZone && (Math.abs(e.getX() - downX) > slop || Math.abs(e.getY() - downY) > slop)) inZone = false;
                    return false;
                case MotionEvent.ACTION_UP:
                    if (inZone && SystemClock.uptimeMillis() - downAt <= TAP_MS) {
                        inZone = false;
                        setCollapsed(true);
                        return true; // ปุ่มข้างใต้ได้ CANCEL ไม่ถูกกด
                    }
                    return false;
                default:
                    return false;
            }
        }
    }

    /** ลากแผ่นเล็กเพื่อย้าย */
    private final class Drag implements View.OnTouchListener {
        private float downX, downY;
        private int startX, startY;
        private long downAt;
        private boolean moved;
        private final int slop = ViewConfiguration.get(OverlayService.this).getScaledTouchSlop();

        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    downAt = SystemClock.uptimeMillis();
                    startX = lp.x;
                    startY = lp.y;
                    moved = false;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    if (!moved && Math.abs(dx) < slop && Math.abs(dy) < slop) return true;
                    moved = true;
                    lp.x = startX + Math.round(dx);
                    lp.y = startY + Math.round(dy);
                    try {
                        wm.updateViewLayout(rootView, lp);
                    } catch (RuntimeException ignored) {
                        // หน้าต่างถูกถอดระหว่างลาก
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (moved) {
                        place(true);
                    } else if (v == headRow && e.getActionMasked() == MotionEvent.ACTION_UP
                            && SystemClock.uptimeMillis() - downAt <= TAP_MS) {
                        // แตะแถบหัว (ป้ายชนิดจุด เช่น ปริศนา สีฟ้า) โดยไม่ลาก = ย่อ เหมือนปุ่ม ย่อ
                        setCollapsed(true);
                    }
                    return true;
                default:
                    return false;
            }
        }
    }

    // ───────── วาด ─────────

    private void render() {
        Walker w = store.walker;
        if (w == null || wm == null) return;
        if (builtLang != L.get()) {
            // ผู้ใช้เปลี่ยนภาษาในแอป: ป้ายบนปุ่มถูกเขียนตอนสร้าง จึงสร้างหน้าต่างใหม่ทั้งชุดด้วยภาษาใหม่ (ตำแหน่งกับสถานะย่อคงเดิม)
            flashing = false;
            flashKey = null;
            handler.removeCallbacks(endFlash);
            handler.removeCallbacks(hideSummary);
            handler.removeCallbacks(disarmClose);
            cancelHold();
            removeWindows();
            build();
            startInForeground(); // ข้อความของแถบแจ้งเตือนเป็นภาษาใหม่ด้วย
        }
        if (rootView == null) return;
        if (!w.city.id.equals(savedOverlayCity)) {
            savedOverlayCity = w.city.id;
            store.prefs.edit().putString("overlayCity", w.city.id).apply();
        }
        Pt p = w.current();

        // ปุ่มกลม: โชว์จุดที่ดูอยู่ กรอบเขียวถ้าเก็บแล้ว
        boolean isDone = w.currentDone();
        boolean lock = w.atLock();
        if (flashing && flashKey != null && flashKey.equals(w.curKey())) bubble.showCheck();
        else if (lock) bubble.showLocked();
        else if (p != null) bubble.show(p, isDone);
        else bubble.showMessage(L.t("ไม่มี", "None", "无"));
        // หน้าต่างรายละเอียดที่เปิดค้างอยู่เป็นของจุดก่อนหน้า จุดเปลี่ยนแล้ว (กดค้างเก็บจากอีกหน้า สลับโหมด) = ปิด
        if (detail != null && (p == null || !p.key.equals(detailKey))) closeDetail();
        if (collapsed) return;
        int done = w.doneCount(), cnt = w.count();

        // แถวสลับโหมด: โชว์เมื่อเมืองนี้มีจุดเก็บของสะสม ปุ่มของโหมดที่ใช้อยู่เป็นสีเด่น
        boolean hasCol = store.data != null && store.data.col.length > 0;
        boolean colMode = w.city.collectMode;
        modeRow.setVisibility(hasCol ? View.VISIBLE : View.GONE);
        if (hasCol) {
            mExplore.setText(modeExplore());
            mCollect.setText(modeCollect() + " " + store.data.col.length);
            mExplore.setTextColor(colMode ? Ui.SUB : Ui.ACCENT);
            mCollect.setTextColor(colMode ? Ui.VIOLET : Ui.SUB);
            mExplore.setBackground(Ui.pressable(this, colMode ? 0x00000000 : Ui.tint(Ui.ACCENT, 0x22), 10, colMode ? Ui.LINE : Ui.tint(Ui.ACCENT, 0xCC)));
            mCollect.setBackground(Ui.pressable(this, colMode ? Ui.tint(Ui.VIOLET, 0x22) : 0x00000000, 10, colMode ? Ui.tint(Ui.VIOLET, 0xCC) : Ui.LINE));
        }

        // ลำดับจุด สรุป และจำนวนจุดที่ล็อก
        bPos.setText(Ui.posText(w));
        bPos.setEnabled(cnt > 0);
        bPos.setAlpha(cnt > 0 ? 1f : 0.35f);
        vSum.setText(Ui.summaryShort(done, cnt));
        vLock.setVisibility(w.hasLock() ? View.VISIBLE : View.GONE);
        // บอกแค่จำนวน บรรทัดเดียว แผ่นเล็กจะได้ไม่สูงเกิน (ล็อกสำหรับใคร บอกที่ช่องล็อกท้ายเส้นทางกับป้ายข้างปุ่มกลม)
        if (w.hasLock()) vLock.setText(Ui.lockLine(w.city.hidden));
        if (padOpen) renderPad(null);

        boolean help = p != null && p.more;
        bHelp.setVisibility(help ? View.VISIBLE : View.GONE);
        if (lock) {
            vBadge.setVisibility(View.VISIBLE);
            vBadge.setText(L.t("ล็อก", "Locked", "已锁定"));
            Ui.catIcon(vBadge, -1, 0, 0);
            vBadge.setTextColor(Ui.GOLD);
            vBadge.setBackground(Ui.box(this, Ui.tint(Ui.GOLD, 0x30), 20, 0));
            vScene.setText(w.city.name);
            readout.setVisibility(View.GONE);
            vGuide.setText(Ui.lockTitle() + "\n" + Ui.lockWho());
            vInfo.setVisibility(View.VISIBLE);
            vInfo.setText(Ui.lockCount(w) + (store.loggedIn() ? "" : "\n" + L.t("เข้าสู่ระบบได้ในแอป (แตะ เปิดแอป)", "Sign in inside the app (tap Open app)", "可在应用内登录（点 打开应用）")));
        } else if (p == null) {
            vBadge.setVisibility(View.GONE);
            vScene.setText(w.city.name);
            readout.setVisibility(View.GONE);
            vGuide.setText(L.t("ไม่มีจุดชนิดนี้ในเมืองนี้", "No points of this type on this map", "本地图没有此类点位"));
            vInfo.setVisibility(View.GONE);
        } else {
            int col = isDone ? Ui.GREEN : Ui.catColor(p.cat);
            vBadge.setVisibility(View.VISIBLE);
            vBadge.setText(Pt.catName(p.cat) + (isDone ? "  ✓ " + L.t("เก็บแล้ว", "Collected", "已收集") : ""));
            vBadge.setTextColor(col);
            vBadge.setBackground(Ui.box(this, Ui.tint(col, 0x30), 20, 0));
            Ui.catIcon(vBadge, p.cat, 14, col);
            String scene = Ui.sceneText(w);
            vScene.setText(scene == null ? "" : scene);
            readout.setVisibility(View.VISIBLE);
            readout.set(p);
            vGuide.setText(Ui.guideText(w));
            StringBuilder info = new StringBuilder();
            if (p.title != null) info.append(p.title);
            if (p.body != null) info.append(info.length() > 0 ? "\n" : "").append(p.body);
            vInfo.setVisibility(info.length() > 0 ? View.VISIBLE : View.GONE);
            vInfo.setText(info);
        }
        boolean many = cnt > 1 || (cnt > 0 && w.hasLock());
        for (TextView t : new TextView[] {bPrev, bNext}) {
            t.setEnabled(many);
            t.setAlpha(many ? 1f : 0.35f);
        }
        bToggle.setEnabled(p != null);
        bToggle.setAlpha(p != null ? 1f : 0.35f);
        if (lock) {
            bToggle.setText(L.t("ล็อกอยู่", "Locked", "已锁定"));
            bToggle.setTextSize(14);
            bToggle.setTextColor(Ui.GOLD);
            bToggle.setBackground(Ui.box(this, 0xFF1C1708, 12, Ui.tint(Ui.GOLD, 0x99)));
            panel.setBackground(Ui.box(this, 0xF4090D13, 16, Ui.tint(Ui.GOLD, 0x99)));
            return;
        }
        // ปุ่มกลาง: ยังไม่เก็บ = ปุ่มหลัก · เก็บแล้ว = กรอบเขียว กดซ้ำเพื่อกลับเป็นยังไม่เก็บ
        bToggle.setText(isDone ? L.t("✓ เก็บแล้ว แตะซ้ำ = ยังไม่เก็บ", "✓ Collected, tap again to undo", "✓ 已收集，再点一次取消") : L.t("เก็บแล้ว", "Collected", "已收集"));
        bToggle.setTextSize(isDone ? 12 : 14);
        bToggle.setTextColor(isDone ? Ui.GREEN : Ui.ON_ACCENT);
        bToggle.setBackground(isDone ? Ui.pressable(this, 0xFF0D2219, 12, Ui.GREEN) : Ui.primaryBg(this, 12));
        // กรอบของแผ่นเล็ก: เขียว = จุดนี้เก็บแล้ว
        panel.setBackground(Ui.box(this, 0xF4090D13, 16, isDone ? Ui.GREEN : Ui.tint(Ui.ACCENT, 0x66)));
    }
}
