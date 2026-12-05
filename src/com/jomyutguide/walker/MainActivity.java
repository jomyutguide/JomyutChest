package com.jomyutguide.walker;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.jomyutguide.walker.core.Api;
import com.jomyutguide.walker.core.CityData;
import com.jomyutguide.walker.core.L;
import com.jomyutguide.walker.core.TickEngine;
import com.jomyutguide.walker.core.Pt;
import com.jomyutguide.walker.core.Walker;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * หน้าจอหลัก สลับ 3 หน้าในหน้าเดียว ไม่เปิดหน้าใหม่ให้เสียเวลา
 *   เลือกเมือง   สรุปรวมทุกเมือง + ความคืบหน้ารายเมือง + ปุ่มเลือกภาษา (ไทย EN 中文 แบบเดียวกับเว็บ)
 *   เดินเก็บ     จุดปัจจุบัน คำแนะนำ แผนที่ย่อ ปุ่มเก็บ ลูกศรเลื่อนดู ไปจุดที่ N
 *   ดูหลายจุด    ทุกจุดของเมืองเป็นการ์ดเรียงหลายคอลัมน์แบบหน้าสำรวจของเว็บ บอกว่าจุดไหนเก็บแล้ว (กรอบเขียว) ติ๊กได้ทีละจุด
 * หน้าต่างรายละเอียดของจุด (เครื่องหมาย ?) วางทับหน้าปัจจุบัน ใช้การ์ดตัวเดียวกับของปุ่มลอย (DetailSheet)
 */
public final class MainActivity extends Activity {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int CITIES = 0, WALK = 1, LIST = 2;

    private Store store;
    private FrameLayout root;
    private int screen = CITIES;
    private boolean pendingOverlay;
    private boolean askedNotif;
    /** ถามเรื่องซิงก์ไปแล้วในรอบที่เปิดแอปนี้ (ปิดหน้าต่างโดยไม่เลือก = ไม่ถามซ้ำจนกว่าจะเปิดแอปใหม่) */
    private boolean askedSync;
    /** หน้าเลือกเมืองที่แสดงอยู่ ใช้จำตำแหน่งเลื่อนตอนวาดใหม่เพราะตัวเลขเปลี่ยนจากการซิงก์ */
    private ScrollView citiesView;
    private String fetching;
    /** หน้าต่างรายละเอียดของจุดที่เปิดทับอยู่ (null = ไม่ได้เปิด) */
    private View detailView;

    // หน้าเดินเก็บ
    private TextView vName, vProg, vLeft, vBadge, vWhere, vTitle, vBody, vGuide, vUpsell, vDoneMsg, vHelp, vPos;
    private TextView bPrev, bNext, bToggle;
    private LinearLayout vCard;
    /** แถวตัวกรองชนิด (ซ่อนในโหมดของสะสม) กับแถวสลับโหมด (ซ่อนเมื่อเมืองไม่มีจุดของสะสม) */
    private LinearLayout vChipRow, vModeRow;
    private TextView mExplore, mCollect, vColInfo;
    /** รายการจุดที่สร้างไว้เป็นของตัวเดินเก็บตัวไหน (สลับโหมดหรือข้อมูลใหม่ = ต้องสร้างแถวใหม่) */
    private Walker listFor;
    private final TextView[] chips = new TextView[3];
    private Ui.Ring vRing;
    private Ui.Readout vReadout;
    private MiniMapView vMap;

    // หน้าดูหลายจุด
    private static final int F_ALL = 0, F_TODO = 1, F_DONE = 2, F_MORE = 3;
    /** ความกว้างขั้นต่ำของการ์ดหนึ่งใบ (dp) จอกว้างเท่าไหร่ก็วางได้เท่าที่พอ: มือถือแนวตั้ง 2 คอลัมน์ แนวนอน 4 ถึง 6 */
    private static final int CELL_MIN_DP = 158;
    private static final int CELL_MAX_COLS = 6;
    private int listFilter = F_ALL;
    private int listCols = 1;
    private final List<Integer> listRows = new ArrayList<Integer>();
    private RowAdapter listAdapter;
    private ListView listView;
    private TextView lSum;
    private Ui.Ring lRing;
    private final TextView[] lChips = new TextView[4];

    private final Runnable onChange = new Runnable() {
        public void run() {
            if (screen == WALK) render();
            else if (screen == LIST) renderList(false);
            else if (screen == CITIES && store.takeCitiesDirty()) {
                // ตัวเลขของเมืองเปลี่ยนเพราะของที่ติ๊กไว้จากหน้าเว็บหรือเครื่องอื่น: วาดใหม่ที่ตำแหน่งเลื่อนเดิม
                final int y = citiesView == null ? 0 : citiesView.getScrollY();
                showCities();
                final ScrollView sv = citiesView;
                if (sv != null && y > 0) {
                    sv.post(new Runnable() {
                        public void run() {
                            sv.scrollTo(0, y);
                        }
                    });
                }
            }
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = Store.get(this);
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        setContentView(root);

        String last = store.walker != null ? store.walker.city.id : store.lastCity();
        if (last == null || store.info(last) == null || !openCity(last)) showCities();
        handleIntent(getIntent());

        store.checkSessionOnce(new Runnable() {
            public void run() {
                toast(store.loggedIn()
                        ? L.t("ระดับสมาชิกเปลี่ยน โหลดข้อมูลตามสิทธิ์ใหม่", "Membership level changed, reloading data for your access", "会员等级已变更，正在按新权限加载数据")
                        : L.t("หมดเวลาเข้าสู่ระบบ กลับไปใช้ชุดเปิดสาธารณะ", "Session expired, back to the public set", "登录已过期，已切回公开数据"));
                afterAuthChange();
            }
        });
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        handleIntent(i);
    }

    /** ปุ่มลอยสั่งให้เปิดหน้าดูหลายจุด */
    private void handleIntent(Intent i) {
        if (i == null || !"list".equals(i.getStringExtra(OverlayService.EXTRA_OPEN))) return;
        i.removeExtra(OverlayService.EXTRA_OPEN);
        if (store.walker != null) showList();
    }

    @Override
    protected void onResume() {
        super.onResume();
        store.listen(onChange);
        if (screen == WALK) render();
        else if (screen == LIST) renderList(false);
        else showCities();
        if (pendingOverlay) {
            pendingOverlay = false;
            if (Settings.canDrawOverlays(this)) startOverlayFlow();
        }
        store.syncWake();
        maybeAskSync();
    }

    @Override
    protected void onPause() {
        store.unlisten(onChange);
        store.syncFlush();
        super.onPause();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        // หมุนจอ: จำนวนคอลัมน์ของหน้าดูหลายจุดกับขนาดการ์ดรายละเอียดคิดจากความกว้างจอ ต้องคิดใหม่
        closeDetail();
        if (screen == LIST && store.walker != null) {
            root.post(new Runnable() {
                public void run() {
                    if (screen == LIST && store.walker != null) showList();
                }
            });
        }
    }

    @Override
    public void onBackPressed() {
        if (detailView != null) {
            closeDetail();
        } else if (screen == LIST) {
            showWalk();
        } else if (screen == WALK) {
            store.forgetLast();
            showCities();
        } else {
            super.onBackPressed();
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void setScreen(int which, View content) {
        screen = which;
        detailView = null;
        root.removeAllViews();
        root.addView(content, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    private TextView headButton(String label, int color) {
        TextView t = Ui.button(this, label, false);
        t.setTextSize(14);
        if (color != 0) {
            t.setTextColor(color);
            t.setBackground(Ui.pressable(this, Ui.tint(color, 0x18), 12, Ui.tint(color, 0xAA)));
        }
        t.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9));
        return t;
    }

    // ═════════ ภาษา ═════════

    /**
     * ปุ่มเลือกภาษาสามช่องติดกัน ป้ายเขียนด้วยภาษาของตัวเอง (ไทย EN 中文) แบบเดียวกับตัวสลับภาษาของเว็บ
     * เจ้าของสั่ง 4 ธ.ค. 2026: "App ต้องเลือก 3 ภาษาได้ด้วย เหมือนเว็บ"
     */
    private LinearLayout langSwitch() {
        LinearLayout row = Ui.row(this);
        row.setBackground(Ui.box(this, Ui.CARD, 20, Ui.LINE));
        row.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
        for (final int lang : new int[] {L.TH, L.EN, L.ZH}) {
            boolean on = lang == L.get();
            TextView t = Ui.text(this, L.label(lang), 13, on ? Ui.ON_ACCENT : Ui.SOFT, on);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(this, 13), Ui.dp(this, 6), Ui.dp(this, 13), Ui.dp(this, 6));
            t.setBackground(on ? Ui.box(this, Ui.ACCENT, 17, 0) : Ui.pressable(this, 0x00000000, 17, 0));
            t.setContentDescription(L.pick(lang, "ภาษาไทย", "English", "简体中文"));
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    setLang(lang);
                }
            });
            row.addView(t);
        }
        return row;
    }

    /** เปลี่ยนภาษา: หน้าปัจจุบันสร้างใหม่ด้วยภาษาใหม่ ปุ่มลอยที่เปิดอยู่เปลี่ยนตามเอง เมืองที่เปิดค้างยังไม่มีชุดของภาษานั้น = ดึงจากเว็บเบื้องหลัง */
    private void setLang(int lang) {
        if (lang == L.get()) return;
        store.setLang(lang);
        if (screen == WALK && store.walker != null) showWalk();
        else if (screen == LIST && store.walker != null) showList();
        else showCities();
        CityData d = store.data;
        if (store.walker != null && d != null && store.needsFetch(d)) fetchCity(d.id, false);
    }

    private void showLangDialog() {
        final int[] langs = {L.TH, L.EN, L.ZH};
        String[] names = {"ภาษาไทย", "English", "简体中文"};
        int at = L.get() == L.EN ? 1 : L.get() == L.ZH ? 2 : 0;
        new AlertDialog.Builder(this).setTitle(L.t("ภาษา", "Language", "语言"))
                .setSingleChoiceItems(names, at, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        d.dismiss();
                        setLang(langs[which]);
                    }
                }).setNegativeButton(L.t("ยกเลิก", "Cancel", "取消"), null).show();
    }

    // ═════════ หน้าเลือกเมือง ═════════

    private void showCities() {
        store.takeCitiesDirty();
        int pad = Ui.dp(this, 16);
        ScrollView sv = new ScrollView(this);
        citiesView = sv;
        LinearLayout col = Ui.col(this);
        col.setPadding(pad, pad, pad, pad);
        sv.addView(col, new ScrollView.LayoutParams(MATCH, WRAP));

        LinearLayout head = Ui.row(this);
        LinearLayout titles = Ui.col(this);
        titles.addView(Ui.text(this, "JomyutChest", 24, Ui.TEXT, true));
        titles.addView(Ui.text(this, store.loggedIn()
                ? store.username() + "  " + L.t("ระดับ", "Level", "等级") + " " + Store.roleLabel(store.role())
                : L.t("ยังไม่เข้าสู่ระบบ เห็นจุดชุดเปิดสาธารณะ", "Not signed in, showing the public set", "未登录，显示公开数据"), 13, Ui.SUB, false));
        head.addView(titles, Ui.lp(0, WRAP, 1));
        TextView acc = headButton(store.loggedIn() ? L.t("บัญชี", "Account", "账号") : L.t("เข้าสู่ระบบ", "Log in", "登录"), Ui.ACCENT);
        acc.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showAccount();
            }
        });
        head.addView(acc);
        col.addView(head);

        // เลือกภาษา
        LinearLayout langRow = Ui.row(this);
        langRow.addView(Ui.text(this, L.t("ภาษา", "Language", "语言"), 13, Ui.SUB, false));
        langRow.addView(langSwitch(), Ui.lpMargin(WRAP, WRAP, 0, Ui.dp(this, 10), 0, 0, 0));
        col.addView(langRow, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 12), 0, 0));

        // สรุปรวมทุกเมือง
        int[] t = store.totals();
        LinearLayout sum = Ui.row(this);
        sum.setBackground(Ui.box(this, Ui.CARD_HI, 16, Ui.tint(Ui.ACCENT, 0x55)));
        sum.setPadding(pad, Ui.dp(this, 14), pad, Ui.dp(this, 14));
        Ui.Ring ring = new Ui.Ring(this);
        ring.set(t[0], t[1]);
        sum.addView(ring, Ui.lp(Ui.dp(this, 64), Ui.dp(this, 64), 0));
        LinearLayout st = Ui.col(this);
        TextView cap = Ui.text(this, L.t("รวมทุกเมือง", "All maps", "全部地图"), 12, Ui.SUB, false);
        cap.setLetterSpacing(0.08f);
        st.addView(cap);
        st.addView(Ui.text(this, L.f("เก็บแล้ว %d จาก %d จุด", "Collected %d of %d points", "已收集 %d/%d 个点", t[0], t[1]), 18, Ui.TEXT, true));
        st.addView(Ui.text(this, L.f("เหลืออีก %d จุด", "%d points left", "还剩 %d 个点", Math.max(0, t[1] - t[0])), 14, Ui.GREEN, false));
        sum.addView(st, Ui.lpMargin(0, WRAP, 1, pad, 0, 0, 0));
        col.addView(sum, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 12), 0, Ui.dp(this, 6)));

        if (store.cities().isEmpty()) {
            col.addView(Ui.text(this, L.t("ไม่พบรายชื่อเมืองในแอป ลองติดตั้งแอปใหม่อีกครั้ง", "No map list found in the app, try reinstalling",
                    "应用内未找到地图列表，请重新安装"), 15, Ui.TEXT, false));
        }
        for (final Store.CityInfo c : store.cities()) {
            int[] s = store.summary(c);
            boolean full = s[1] > 0 && s[0] >= s[1];
            LinearLayout card = Ui.row(this);
            card.setBackground(Ui.pressable(this, Ui.CARD, 14, full ? Ui.tint(Ui.GREEN, 0xAA) : Ui.LINE));
            card.setPadding(pad, Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
            LinearLayout info = Ui.col(this);
            TextView nm = Ui.text(this, c.name(), 16, Ui.TEXT, true);
            nm.setSingleLine(true);
            nm.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(nm);
            info.addView(Ui.text(this, L.f("เก็บแล้ว %d จาก %d", "Collected %d of %d", "已收集 %d/%d", s[0], s[1])
                    + (s[1] < c.total ? "   " + L.f("ทั้งเมือง %d จุด", "%d on the whole map", "全图 %d 个点", c.total) : ""),
                    13, full ? Ui.GREEN : Ui.SUB, false), Ui.lpMargin(WRAP, WRAP, 0, 0, Ui.dp(this, 3), 0, 0));
            if (c.colCount > 0) {
                int[] cs = store.collectSummary(c);
                info.addView(Ui.text(this, L.f("ของสะสม %d จาก %d", "Collectibles %d of %d", "收集品 %d/%d", cs[0], cs[1]), 13,
                        cs[0] >= cs[1] ? Ui.GREEN : Ui.VIOLET, false), Ui.lpMargin(WRAP, WRAP, 0, 0, Ui.dp(this, 2), 0, 0));
            }
            card.addView(info, Ui.lp(0, WRAP, 1));
            Ui.Ring r = new Ui.Ring(this);
            r.set(s[0], s[1]);
            card.addView(r, Ui.lp(Ui.dp(this, 46), Ui.dp(this, 46), 0));
            card.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    openCity(c.id);
                }
            });
            col.addView(card, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 8), 0, 0));
        }
        col.addView(Ui.text(this, L.t("ข้อมูลและสิทธิ์การมองเห็นเป็นชุดเดียวกับเว็บ jomyutguide.com", "Data and access levels are the same as on jomyutguide.com",
                "数据与可见权限和 jomyutguide.com 网站一致"), 12, Ui.SUB, false), Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 16), 0, 0));
        setScreen(CITIES, sv);
    }

    /** เปิดเมืองจากข้อมูลในเครื่องทันที แล้วค่อยดึงจากเว็บเบื้องหลังถ้าควรอัปเดต คืน false ถ้าไม่มีข้อมูลในเครื่องเลย */
    private boolean openCity(String id) {
        Walker cur = store.walker;
        if (cur != null && cur.city.id.equals(id) && !store.needsFetch(cur.city)) {
            showWalk(); // เมืองเดิมที่ปุ่มลอยถืออยู่ ใช้ตัวเดิม ประวัติย้อนไม่หาย
            return true;
        }
        CityData c = store.loadLocal(id);
        if (c == null) {
            toast(L.t("กำลังโหลดข้อมูลเมืองนี้จากเว็บ", "Loading this map from the website", "正在从网站加载此地图"));
            fetchCity(id, true);
            return false;
        }
        store.openWalker(c);
        showWalk();
        if (store.needsFetch(c)) fetchCity(id, false);
        return true;
    }

    private void fetchCity(final String id, final boolean loud) {
        if (id.equals(fetching)) return;
        fetching = id;
        store.io(new Runnable() {
            public void run() {
                CityData got = null;
                try {
                    got = store.fetch(id);
                } catch (IOException e) {
                    // แจ้งผู้ใช้ข้างล่าง
                }
                final CityData fresh = got;
                store.ui(new Runnable() {
                    public void run() {
                        fetching = null;
                        if (fresh == null) {
                            if (loud) toast(L.t("โหลดข้อมูลจากเว็บไม่ได้ เช็กอินเทอร์เน็ตแล้วลองใหม่", "Could not load from the website, check your internet and try again",
                                    "无法从网站加载，请检查网络后重试"));
                            else if (store.loggedIn()) toast(L.t("ยังโหลดชุดตามสิทธิ์ไม่ได้ ใช้ชุดในเครื่องไปก่อน", "Could not load your access set yet, using the data on this device",
                                    "暂时无法加载对应权限的数据，先使用本机数据"));
                            return;
                        }
                        if (fresh.lang != L.get()) {
                            // ผู้ใช้เปลี่ยนภาษาระหว่างรอ ชุดนี้ถูกเก็บลงแคชของภาษาเดิมแล้ว ไม่เอามาแสดง ดึงของภาษาปัจจุบันต่อ
                            Walker now = store.walker;
                            if (now != null && now.city.id.equals(id) && store.data != null && store.needsFetch(store.data)) fetchCity(id, false);
                            return;
                        }
                        Walker cur = store.walker;
                        boolean same = cur != null && cur.city.id.equals(id);
                        if (!same && !loud) return; // ผู้ใช้ไปเมืองอื่นแล้ว แคชถูกเก็บไว้ใช้รอบหน้า
                        int before = same && store.data != null ? store.data.pts.length : -1;
                        store.swapData(fresh);
                        if (screen == CITIES) {
                            if (loud) showWalk(); // ดึงเงียบ ๆ ตอนอยู่หน้าเลือกเมือง (เพิ่งเปลี่ยนภาษา) ไม่พาไปหน้าอื่น
                        } else if (screen == LIST) {
                            renderList(true);
                        } else {
                            render();
                        }
                        if (loud || before != fresh.pts.length) {
                            toast(L.f("อัปเดตข้อมูลแล้ว %d จุด", "Data updated, %d points", "数据已更新，共 %d 个点", fresh.pts.length));
                        }
                    }
                });
            }
        });
    }

    private void afterAuthChange() {
        Walker w = store.walker;
        if (screen != CITIES && w != null) {
            CityData c = store.loadLocal(w.city.id);
            if (c != null) store.openWalker(c);
            showWalk();
            fetchCity(w.city.id, false);
        } else {
            showCities();
        }
    }

    // ═════════ หน้าเดินเก็บ ═════════

    private static String modeExplore() {
        return L.t("จุดปริศนา", "Exploration", "探索点");
    }

    private static String modeCollect() {
        return L.t("ของสะสม", "Collectibles", "收集品");
    }

    private static String viewAll() {
        return L.t("ดูหลายจุด", "All points", "全部点位");
    }

    private void showWalk() {
        int pad = Ui.dp(this, 16);
        int g8 = Ui.dp(this, 8);
        LinearLayout page = Ui.col(this);
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        LinearLayout col = Ui.col(this);
        col.setPadding(pad, pad, pad, g8);
        sv.addView(col, new ScrollView.LayoutParams(MATCH, WRAP));
        page.addView(sv, Ui.lp(MATCH, 0, 1));

        // แถวหัว
        LinearLayout head = Ui.row(this);
        TextView home = headButton(L.t("‹ เมือง", "‹ Maps", "‹ 地图"), 0);
        home.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                onBackPressed();
            }
        });
        head.addView(home);
        vName = Ui.text(this, "", 18, Ui.TEXT, true);
        vName.setSingleLine(true);
        vName.setEllipsize(TextUtils.TruncateAt.END);
        head.addView(vName, Ui.lpMargin(0, WRAP, 1, Ui.dp(this, 12), 0, g8, 0));
        // มุมมองเห็นหลายจุดพร้อมกันแบบหน้าสำรวจของเว็บ (เจ้าของสั่ง 4 ธ.ค. 2026 "เพิ่มส่วนของ view มุมมองแบบเห็นหลาย ๆ กล่องแบบในเว็บ")
        TextView grid = headButton(viewAll(), Ui.BLUE);
        grid.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showList();
            }
        });
        head.addView(grid, Ui.lpMargin(WRAP, WRAP, 0, 0, 0, g8, 0));
        TextView ov = headButton(L.t("เปิดปุ่มลอย", "Open bubble", "开启悬浮球"), Ui.ACCENT);
        ov.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startOverlayFlow();
            }
        });
        head.addView(ov);
        col.addView(head);

        // สลับโหมด: จุดปริศนา กับ จุดเก็บของสะสมประจำแมพ (เจ้าของสั่ง 4 ธ.ค. 2026 ให้เลือกได้ตามแผนที่)
        vModeRow = Ui.row(this);
        mExplore = Ui.text(this, modeExplore(), 14, Ui.TEXT, true);
        mCollect = Ui.text(this, modeCollect(), 14, Ui.TEXT, true);
        for (TextView t : new TextView[] {mExplore, mCollect}) {
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setPadding(Ui.dp(this, 10), Ui.dp(this, 9), Ui.dp(this, 10), Ui.dp(this, 9));
        }
        mExplore.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                store.setMode(Store.MODE_EXPLORE);
            }
        });
        mCollect.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                store.setMode(Store.MODE_COLLECT);
            }
        });
        vModeRow.addView(mExplore, Ui.lp(0, WRAP, 1));
        vModeRow.addView(mCollect, Ui.lpMargin(0, WRAP, 1, g8, 0, 0, 0));
        col.addView(vModeRow, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 12), 0, 0));

        // สรุป: เก็บไปเท่าไหร่ เหลือเท่าไหร่ แตะเพื่อดูหลายจุดพร้อมกัน
        LinearLayout sum = Ui.row(this);
        sum.setBackground(Ui.pressable(this, Ui.CARD_HI, 16, Ui.tint(Ui.ACCENT, 0x55)));
        sum.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        vRing = new Ui.Ring(this);
        sum.addView(vRing, Ui.lp(Ui.dp(this, 54), Ui.dp(this, 54), 0));
        LinearLayout st = Ui.col(this);
        vProg = Ui.text(this, "", 17, Ui.TEXT, true);
        st.addView(vProg);
        vLeft = Ui.text(this, "", 13, Ui.GREEN, false);
        st.addView(vLeft, Ui.lpMargin(WRAP, WRAP, 0, 0, Ui.dp(this, 2), 0, 0));
        sum.addView(st, Ui.lpMargin(0, WRAP, 1, Ui.dp(this, 14), 0, g8, 0));
        sum.addView(Ui.text(this, viewAll() + " ›", 13, Ui.ACCENT, false));
        sum.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showList();
            }
        });
        col.addView(sum, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 12), 0, 0));

        // ตัวกรองชนิด
        LinearLayout cr = Ui.row(this);
        for (int i = 0; i < 3; i++) {
            final int cat = i;
            TextView ch = Ui.text(this, "", 13, Ui.TEXT, false);
            ch.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 12), Ui.dp(this, 7));
            ch.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Walker w = store.walker;
                    if (w == null) return;
                    int bit = 1 << cat;
                    w.setMask(w.mask() == bit ? Walker.ALL : bit);
                    store.changed();
                }
            });
            chips[i] = ch;
            cr.addView(ch, Ui.lpMargin(WRAP, WRAP, 0, 0, 0, g8, 0));
        }
        col.addView(cr, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 12), 0, 0));
        vChipRow = cr;

        // โหมดของสะสม: ชื่อของสะสมของเมืองนี้ แลกที่ไหน และเคล็ดลับ
        vColInfo = Ui.text(this, "", 13, Ui.SOFT, false);
        vColInfo.setLineSpacing(0, 1.15f);
        vColInfo.setBackground(Ui.box(this, Ui.tint(Ui.VIOLET, 0x14), 12, Ui.tint(Ui.VIOLET, 0x66)));
        vColInfo.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9));
        col.addView(vColInfo, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 12), 0, 0));

        // การ์ดจุดปัจจุบัน
        LinearLayout card = Ui.col(this);
        vCard = card;
        card.setBackground(Ui.box(this, Ui.CARD, 16, Ui.LINE));
        card.setPadding(pad, Ui.dp(this, 14), pad, pad);
        LinearLayout top = Ui.row(this);
        vBadge = Ui.text(this, "", 13, Ui.TEXT, true);
        vBadge.setPadding(Ui.dp(this, 10), Ui.dp(this, 3), Ui.dp(this, 10), Ui.dp(this, 3));
        top.addView(vBadge);
        vWhere = Ui.text(this, "", 13, Ui.GOLD, false);
        top.addView(vWhere, Ui.lpMargin(0, WRAP, 1, Ui.dp(this, 10), 0, g8, 0));
        // ปุ่ม ? อ่านรายละเอียดเต็มพร้อมภาพประกอบ (โผล่เฉพาะจุดที่มี)
        vHelp = Ui.pill(this, "? " + L.t("วิธีทำ", "How to", "方法"), Ui.ACCENT);
        vHelp.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        vHelp.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Walker w = store.walker;
                if (w != null && w.current() != null) showDetail(w.current(), w.currentDone(), Ui.sceneText(w));
            }
        });
        top.addView(vHelp);
        card.addView(top);
        vDoneMsg = Ui.text(this, "", 24, Ui.GREEN, true);
        card.addView(vDoneMsg, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 6), 0, 0));
        // ตัวเลขพิกัด: ใหญ่ขึ้นจาก 36 เป็น 50 ป้าย X Y สูง จาก 11 เป็น 15 ตัวหนา (เจ้าของสั่ง 4 ธ.ค. 2026 "ขยายขนาด X Y สูง ให้เห็นชัดหน่อย")
        vReadout = new Ui.Readout(this, 50, 15);
        card.addView(vReadout, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 12), 0, 0));
        vTitle = Ui.text(this, "", 15, Ui.TEXT, true);
        card.addView(vTitle, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 12), 0, 0));
        vBody = Ui.text(this, "", 14, Ui.SOFT, false);
        vBody.setLineSpacing(0, 1.15f);
        card.addView(vBody, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 2), 0, 0));
        vGuide = Ui.text(this, "", 13, Ui.SUB, false);
        card.addView(vGuide, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 10), 0, 0));
        col.addView(card, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 12), 0, 0));

        vMap = new MiniMapView(this);
        col.addView(vMap, Ui.lpMargin(MATCH, Ui.dp(this, 140), 0, 0, Ui.dp(this, 10), 0, 0));

        // ทางลัด
        LinearLayout links = Ui.row(this);
        TextView near = Ui.pill(this, L.t("เริ่มจากจุดใกล้ตัว", "Start near me", "从附近开始"), Ui.BLUE);
        near.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showNear();
            }
        });
        links.addView(near);
        // ไปดูจุดลำดับที่ต้องการ (เจ้าของสั่ง 4 ธ.ค. 2026 "ระบุลำดับกล่องได้ด้วยว่าจะดูกล่องที่เท่าไหร่ จากทั้งหมดที่ไม่ได้ lock ไว้")
        vPos = Ui.pill(this, "", Ui.ACCENT);
        vPos.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showJump();
            }
        });
        links.addView(vPos, Ui.lpMargin(WRAP, WRAP, 0, g8, 0, 0, 0));
        links.addView(new View(this), Ui.lp(0, 1, 1));
        TextView more = Ui.pill(this, L.t("เพิ่มเติม", "More", "更多"), Ui.SUB);
        more.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showMore();
            }
        });
        links.addView(more);
        col.addView(links, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 10), 0, 0));

        vUpsell = Ui.text(this, "", 13, Ui.GOLD, false);
        vUpsell.setPadding(0, Ui.dp(this, 10), 0, 0);
        vUpsell.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (!store.loggedIn()) showLogin();
                else toast(L.t("บัญชีนี้ยังไม่ใช่สมาชิกกิลด์ ดูวิธีสมัครได้บนเว็บ", "This account is not a guild member yet, see the website for how to join",
                        "此账号还不是帮会成员，加入方法请见网站"));
            }
        });
        col.addView(vUpsell);

        // ปุ่มหลัก ตรึงไว้ล่างจอ กดได้เสมอไม่ต้องเลื่อน
        LinearLayout btns = Ui.row(this);
        btns.setPadding(pad, g8, pad, pad);
        // ลูกศรซ้ายขวา = เลื่อนดูจุดก่อนหน้ากับถัดไป ไม่แตะเครื่องหมาย · ปุ่มกลาง = เก็บแล้ว กดซ้ำ = ยังไม่เก็บ
        bPrev = Ui.button(this, "‹", false);
        bNext = Ui.button(this, "›", false);
        bToggle = Ui.button(this, L.t("เก็บแล้ว", "Collected", "已收集"), true);
        bToggle.setTextSize(17);
        int tall = Ui.dp(this, 15);
        for (TextView t : new TextView[] {bPrev, bNext}) {
            t.setTextSize(26);
            t.setIncludeFontPadding(false);
            t.setPadding(Ui.dp(this, 22), Ui.dp(this, 9), Ui.dp(this, 22), Ui.dp(this, 13));
        }
        bToggle.setPadding(bToggle.getPaddingLeft(), tall, bToggle.getPaddingRight(), tall);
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
        btns.addView(bPrev, Ui.lpMargin(WRAP, WRAP, 0, 0, 0, g8, 0));
        btns.addView(bToggle, Ui.lp(0, WRAP, 1));
        btns.addView(bNext, Ui.lpMargin(WRAP, WRAP, 0, g8, 0, 0, 0));
        page.addView(btns, Ui.lp(MATCH, WRAP, 0));

        setScreen(WALK, page);
        render();
    }

    private static void show(TextView v, CharSequence s) {
        boolean has = s != null && s.length() > 0;
        v.setVisibility(has ? View.VISIBLE : View.GONE);
        if (has) v.setText(s);
    }

    private static void enable(TextView v, boolean on) {
        v.setEnabled(on);
        v.setAlpha(on ? 1f : 0.35f);
    }

    private static String collectedMark() {
        return "  ✓ " + L.t("เก็บแล้ว", "Collected", "已收集");
    }

    private void render() {
        Walker w = store.walker;
        if (screen != WALK || w == null || vName == null) return;
        vName.setText(w.city.name);
        boolean lock = w.atLock();
        boolean colMode = w.city.collectMode;
        boolean hasCol = store.data != null && store.data.col.length > 0;
        vModeRow.setVisibility(hasCol ? View.VISIBLE : View.GONE);
        if (hasCol) {
            mCollect.setText(modeCollect() + " " + store.data.col.length);
            mExplore.setTextColor(colMode ? Ui.SUB : Ui.ACCENT);
            mCollect.setTextColor(colMode ? Ui.VIOLET : Ui.SUB);
            mExplore.setBackground(Ui.pressable(this, colMode ? Ui.CARD : Ui.tint(Ui.ACCENT, 0x22), 12, colMode ? Ui.LINE : Ui.tint(Ui.ACCENT, 0xCC)));
            mCollect.setBackground(Ui.pressable(this, colMode ? Ui.tint(Ui.VIOLET, 0x22) : Ui.CARD, 12, colMode ? Ui.tint(Ui.VIOLET, 0xCC) : Ui.LINE));
        }
        vChipRow.setVisibility(colMode ? View.GONE : View.VISIBLE);
        show(vColInfo, !colMode ? null
                : (w.city.colName != null ? w.city.colName : L.t("ของสะสมประจำแมพ", "Map collectibles", "地图收集品"))
                        + (w.city.colInfo != null ? "\n" + w.city.colInfo : ""));
        int done = w.doneCount(), cnt = w.count();
        vRing.set(done, cnt);
        vProg.setText(L.f("เก็บแล้ว %d จาก %d", "Collected %d of %d", "已收集 %d/%d", done, cnt));
        vLeft.setText(w.remaining() == 0 && cnt > 0 ? L.t("เก็บครบแล้ว", "All collected", "已全部收集")
                : L.f("เหลือ %d จุด", "%d left", "剩余 %d 个点", w.remaining())
                        + (lock ? "   " + L.t("จุดถัดไปถูกล็อก", "next point is locked", "下一个点已锁定")
                        : w.current() != null ? "   " + L.f("ดูอยู่จุดที่ %d", "viewing point %d", "正在看第 %d 点", w.position()) : ""));
        vPos.setText(Ui.posText(w));
        enable(vPos, cnt > 0);

        for (int i = 0; i < 3; i++) {
            boolean on = (w.mask() & (1 << i)) != 0;
            int col = Ui.catColor((byte) i);
            chips[i].setText(Pt.catName((byte) i) + " " + w.countCat((byte) i));
            chips[i].setTextColor(on ? col : Ui.SUB);
            Ui.catIcon(chips[i], i, 14, on ? col : Ui.SUB);
            chips[i].setBackground(Ui.pressable(this, on ? Ui.tint(col, 0x22) : Ui.CARD, 20, on ? Ui.tint(col, 0xCC) : Ui.LINE));
        }

        Pt p = w.current();
        boolean isDone = w.currentDone();
        vHelp.setVisibility(p != null && p.more ? View.VISIBLE : View.GONE);
        // กรอบการ์ด: เขียว = จุดนี้เก็บแล้ว
        vCard.setBackground(Ui.box(this, isDone ? 0xFF0D2219 : Ui.CARD, 16, isDone ? Ui.GREEN : Ui.LINE));
        if (lock) {
            // ช่องล็อกท้ายเส้นทาง: บัญชีนี้ยังไม่เห็นจุดที่เหลือ
            vCard.setBackground(Ui.box(this, 0xFF1C1708, 16, Ui.tint(Ui.GOLD, 0x99)));
            vBadge.setVisibility(View.VISIBLE);
            vBadge.setText(L.t("ล็อก", "Locked", "已锁定"));
            Ui.catIcon(vBadge, -1, 0, 0);
            vBadge.setTextColor(Ui.GOLD);
            vBadge.setBackground(Ui.box(this, Ui.tint(Ui.GOLD, 0x26), 20, 0));
            show(vWhere, null);
            show(vDoneMsg, null);
            vReadout.setVisibility(View.GONE);
            show(vTitle, Ui.lockTitle());
            show(vBody, Ui.lockWho() + "\n" + Ui.lockCount(w)
                    + (store.loggedIn() ? "" : "\n" + L.t("มีบัญชีอยู่แล้ว แตะข้อความสีทองด้านล่างเพื่อเข้าสู่ระบบ", "Already have an account? Tap the gold text below to log in",
                            "已有账号？点击下方金色文字登录")));
            show(vGuide, L.t("กดลูกศรเพื่อกลับไปดูจุดที่เปิดให้เห็น", "Use the arrows to go back to the visible points", "按箭头返回可见的点"));
        } else if (p == null) {
            vBadge.setVisibility(View.GONE);
            show(vWhere, null);
            show(vDoneMsg, colMode ? L.t("เมืองนี้ยังไม่มีจุดของสะสม", "This map has no collectible points yet", "本地图暂无收集品点位")
                    : L.t("ไม่มีจุดชนิดนี้ในเมืองนี้", "No points of this type on this map", "本地图没有此类点位"));
            vReadout.setVisibility(View.GONE);
            show(vTitle, null);
            show(vBody, null);
            show(vGuide, null);
        } else {
            int col = isDone ? Ui.GREEN : Ui.catColor(p.cat);
            vBadge.setVisibility(View.VISIBLE);
            vBadge.setText(Pt.catName(p.cat) + (isDone ? collectedMark() : ""));
            vBadge.setTextColor(col);
            vBadge.setBackground(Ui.box(this, Ui.tint(col, 0x26), 20, 0));
            Ui.catIcon(vBadge, p.cat, 15, col);
            show(vWhere, Ui.sceneText(w));
            show(vDoneMsg, w.remaining() == 0 && w.city.hidden > 0
                    ? L.t("ครบทุกจุดที่บัญชีนี้เห็นแล้ว", "Every point visible to this account is collected", "此账号可见的点已全部收集") : null);
            vReadout.setVisibility(View.VISIBLE);
            vReadout.set(p);
            show(vTitle, p.title);
            show(vBody, p.body);
            show(vGuide, Ui.guideText(w));
        }
        boolean many = cnt > 1 || (cnt > 0 && w.hasLock());
        enable(bPrev, many);
        enable(bNext, many);
        enable(bToggle, p != null);
        // ปุ่มกลาง: ยังไม่เก็บ = ปุ่มหลัก "เก็บแล้ว" · เก็บแล้ว = กรอบเขียว กดซ้ำเพื่อกลับเป็นยังไม่เก็บ
        bToggle.setText(isDone ? L.t("✓ เก็บแล้ว  แตะอีกครั้ง = ยังไม่เก็บ", "✓ Collected, tap again to undo", "✓ 已收集，再点一次取消")
                : L.t("เก็บแล้ว", "Collected", "已收集"));
        bToggle.setTextSize(isDone ? 15 : 17);
        bToggle.setTextColor(isDone ? Ui.GREEN : Ui.ON_ACCENT);
        bToggle.setBackground(isDone ? Ui.pressable(this, 0xFF0D2219, 12, Ui.GREEN) : Ui.primaryBg(this, 12));
        if (lock) {
            bToggle.setText(L.t("ล็อกอยู่", "Locked", "已锁定"));
            bToggle.setTextColor(Ui.GOLD);
            bToggle.setBackground(Ui.box(this, 0xFF1C1708, 12, Ui.tint(Ui.GOLD, 0x99)));
        }
        vMap.setVisibility(p == null ? View.GONE : View.VISIBLE);
        vMap.set(w, store.prefs.getBoolean("flipY", false));

        if (w.hasLock()) {
            show(vUpsell, Ui.lockLine(w.city.hidden) + " " + Ui.lockWho()
                    + (store.loggedIn() ? "" : " " + L.t("แตะเพื่อเข้าสู่ระบบ", "Tap to log in", "点击登录")));
        } else {
            show(vUpsell, null);
        }
    }

    // ═════════ หน้าต่างรายละเอียดของจุด ═════════

    /** เปิดหน้าต่างรายละเอียด (วิธีทำเต็มกับภาพประกอบ) ทับหน้าปัจจุบัน แตะพื้นหลัง กดปิด หรือกดย้อนกลับ = ปิด */
    private void showDetail(Pt p, boolean done, String scene) {
        if (p == null) return;
        closeDetail();
        int m = Ui.dp(this, 14);
        int sw = root.getWidth() > 0 ? root.getWidth() : getResources().getDisplayMetrics().widthPixels;
        int sh = root.getHeight() > 0 ? root.getHeight() : getResources().getDisplayMetrics().heightPixels;
        int width = Math.min(sw - 2 * m, Ui.dp(this, 560));
        FrameLayout scrim = new FrameLayout(this);
        scrim.setBackgroundColor(0xCC000000);
        scrim.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                closeDetail();
            }
        });
        View card = DetailSheet.build(this, p, done, scene, width, sh - 2 * m, new Runnable() {
            public void run() {
                closeDetail();
            }
        });
        scrim.addView(card, new FrameLayout.LayoutParams(width, WRAP, Gravity.CENTER));
        root.addView(scrim, new FrameLayout.LayoutParams(MATCH, MATCH));
        detailView = scrim;
    }

    private void closeDetail() {
        if (detailView == null) return;
        root.removeView(detailView);
        detailView = null;
    }

    // ═════════ หน้าดูหลายจุด ═════════

    private void showList() {
        final Walker w0 = store.walker;
        if (w0 == null) return;
        int pad = Ui.dp(this, 16);
        int g8 = Ui.dp(this, 8);
        LinearLayout page = Ui.col(this);
        page.setPadding(pad, pad, pad, 0);

        LinearLayout head = Ui.row(this);
        TextView back = headButton(L.t("‹ กลับ", "‹ Back", "‹ 返回"), 0);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                onBackPressed();
            }
        });
        head.addView(back);
        TextView nm = Ui.text(this, (w0.city.collectMode ? modeCollect() : modeExplore()) + " " + w0.city.name, 18, Ui.TEXT, true);
        nm.setSingleLine(true);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        head.addView(nm, Ui.lpMargin(0, WRAP, 1, Ui.dp(this, 12), 0, 0, 0));
        page.addView(head);

        LinearLayout sum = Ui.row(this);
        sum.setBackground(Ui.box(this, Ui.CARD_HI, 16, Ui.tint(Ui.ACCENT, 0x55)));
        sum.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        lRing = new Ui.Ring(this);
        sum.addView(lRing, Ui.lp(Ui.dp(this, 42), Ui.dp(this, 42), 0));
        lSum = Ui.text(this, "", 15, Ui.TEXT, true);
        sum.addView(lSum, Ui.lpMargin(0, WRAP, 1, Ui.dp(this, 14), 0, 0, 0));
        page.addView(sum, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 10), 0, 0));

        // ตัวกรอง: ทั้งหมด ยังไม่เก็บ เก็บแล้ว และเฉพาะจุดที่มีวิธีทำ (แบบปุ่ม เฉพาะที่มีวิธีทำ ของหน้าสำรวจบนเว็บ)
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout cr = Ui.row(this);
        for (int i = 0; i < lChips.length; i++) {
            final int f = i;
            TextView ch = Ui.text(this, "", 13, Ui.TEXT, false);
            ch.setSingleLine(true);
            ch.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 12), Ui.dp(this, 7));
            ch.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    listFilter = f;
                    renderList(true);
                    if (listView != null) listView.setSelection(0);
                }
            });
            lChips[i] = ch;
            cr.addView(ch, Ui.lpMargin(WRAP, WRAP, 0, 0, 0, g8, 0));
        }
        hs.addView(cr);
        page.addView(hs, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 10), 0, 0));
        page.addView(Ui.text(this, L.t("แตะการ์ดเพื่อไปจุดนั้น แตะช่องขวาหรือกดค้างที่การ์ด เพื่อติ๊กเก็บแล้วหรือเอาติ๊กออก แตะ ? เพื่ออ่านวิธีทำ",
                "Tap a card to go to that point. Tap the box on the right or hold the card to mark it collected or undo. Tap ? to read the how-to.",
                "点卡片前往该点。点右侧方框或长按卡片可标记已收集或取消。点 ? 查看方法。"), 12, Ui.SUB, false),
                Ui.lpMargin(MATCH, WRAP, 0, 0, g8, 0, Ui.dp(this, 6)));

        // จำนวนคอลัมน์ตามความกว้างจอ: การ์ดกว้างอย่างน้อย CELL_MIN_DP
        int sw = root.getWidth() > 0 ? root.getWidth() : getResources().getDisplayMetrics().widthPixels;
        int gap = g8;
        listCols = Math.max(1, Math.min(CELL_MAX_COLS, (sw - 2 * pad + gap) / (Ui.dp(this, CELL_MIN_DP) + gap)));

        listView = new ListView(this);
        listView.setDivider(null);
        listView.setSelector(new android.graphics.drawable.ColorDrawable(0));
        listView.setCacheColorHint(0);
        listView.setVerticalScrollBarEnabled(true);
        if (w0.hasLock()) {
            // แถวท้ายรายการ: จุดที่เหลือของเมืองนี้บัญชีนี้ยังไม่เห็น
            TextView lk = Ui.text(this, Ui.lockTitle() + " " + Ui.lockCount(w0) + "\n" + Ui.lockWho(), 13, Ui.GOLD, false);
            lk.setLineSpacing(0, 1.15f);
            lk.setBackground(Ui.box(this, 0xFF1C1708, 14, Ui.tint(Ui.GOLD, 0x99)));
            lk.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
            LinearLayout wrapLk = Ui.col(this);
            wrapLk.setPadding(0, 0, 0, Ui.dp(this, 12));
            wrapLk.addView(lk, Ui.lp(MATCH, WRAP, 0));
            listView.addFooterView(wrapLk, null, false);
        }
        listAdapter = new RowAdapter();
        listView.setAdapter(listAdapter);
        page.addView(listView, Ui.lp(MATCH, 0, 1));

        setScreen(LIST, page);
        listFor = null;
        renderList(true);
        // เลื่อนไปที่แถวของจุดปัจจุบัน
        int at = listRows.indexOf(w0.index());
        if (at >= 0 && at / listCols > 1) listView.setSelection(at / listCols - 1);
    }

    /** ไปดูจุดนั้นในหน้าเดินเก็บ ได้ทั้งที่เก็บแล้วและยังไม่เก็บ (ย้อนดูพิกัดเฉย ๆ ไม่แตะเครื่องหมาย) */
    private void openPoint(int i) {
        Walker w = store.walker;
        if (w == null || i < 0 || i >= w.size()) return;
        if (w.goTo(i)) {
            store.changed();
            showWalk();
        }
    }

    private void togglePoint(int i) {
        Walker w = store.walker;
        if (w == null || i < 0 || i >= w.size()) return;
        boolean now = w.toggleDone(i);
        store.changed(); // เรียก renderList ผ่านตัวฟัง
        toast(now ? L.t("ติ๊กว่าเก็บแล้ว", "Marked collected", "已标记为已收集") : L.t("เอาติ๊กออกแล้ว", "Mark removed", "已取消标记"));
    }

    /** rebuild = สร้างรายการแถวใหม่ตามตัวกรอง (ไม่งั้นแค่วาดสถานะใหม่ การ์ดไม่กระโดดหายตอนติ๊ก) */
    private void renderList(boolean rebuild) {
        Walker w = store.walker;
        if (screen != LIST || w == null || listAdapter == null) return;
        if (w != listFor) {
            // สลับโหมดหรือข้อมูลใหม่เข้ามาระหว่างเปิดหน้านี้ (ปุ่มลอยก็สลับได้) เลขแถวเดิมใช้ไม่ได้แล้ว
            listFor = w;
            rebuild = true;
        }
        int n = w.size(), done = w.doneAll(), more = 0;
        for (int i = 0; i < n; i++) if (w.at(i).more) more++;
        if (listFilter == F_MORE && more == 0) listFilter = F_ALL;
        if (rebuild) {
            listRows.clear();
            for (int i = 0; i < n; i++) {
                boolean d = w.isDone(i);
                if (listFilter == F_ALL || (listFilter == F_MORE ? w.at(i).more : (listFilter == F_DONE) == d)) listRows.add(i);
            }
        }
        lRing.set(done, n);
        lSum.setText(L.f("เก็บแล้ว %d จาก %d   เหลือ %d จุด", "Collected %d of %d   %d left", "已收集 %d/%d   剩余 %d 个点", done, n, n - done));
        String[] names = {
            L.f("ทั้งหมด %d", "All %d", "全部 %d", n),
            L.f("ยังไม่เก็บ %d", "Not collected %d", "未收集 %d", n - done),
            L.f("เก็บแล้ว %d", "Collected %d", "已收集 %d", done),
            "? " + L.f("มีวิธีทำ %d", "With how-to %d", "有方法 %d", more),
        };
        int[] cols = {Ui.ACCENT, Ui.BLUE, Ui.GREEN, Ui.ACCENT};
        for (int i = 0; i < lChips.length; i++) {
            boolean on = listFilter == i;
            lChips[i].setVisibility(i == F_MORE && more == 0 ? View.GONE : View.VISIBLE);
            lChips[i].setText(names[i]);
            lChips[i].setTextColor(on ? cols[i] : Ui.SUB);
            lChips[i].setBackground(Ui.pressable(this, on ? Ui.tint(cols[i], 0x22) : Ui.CARD, 20, on ? Ui.tint(cols[i], 0xCC) : Ui.LINE));
        }
        listAdapter.notifyDataSetChanged();
    }

    /**
     * หน้าดูหลายจุด: แถวละ listCols การ์ด ใช้แถวซ้ำตามที่เลื่อน (เมืองใหญ่สุดมีพันกว่าจุด สร้างทุกการ์ดพร้อมกันจะหนัก)
     * การ์ดหนึ่งใบ = ไอคอนชนิดจุด พิกัด ความสูง ลำดับ ชื่อ ช่องติ๊ก และเครื่องหมาย ? ถ้ามีวิธีทำ แบบการ์ดของหน้าสำรวจบนเว็บ
     */
    private final class RowAdapter extends BaseAdapter {
        public int getCount() {
            return (listRows.size() + listCols - 1) / listCols;
        }

        public Object getItem(int pos) {
            return pos;
        }

        public long getItemId(int pos) {
            return pos;
        }

        @Override
        public boolean areAllItemsEnabled() {
            return false;
        }

        @Override
        public boolean isEnabled(int pos) {
            return false; // ตัวแถวไม่รับการแตะ การ์ดข้างในรับเอง
        }

        private Cell makeCell() {
            final MainActivity a = MainActivity.this;
            final Cell c = new Cell();
            c.box = Ui.col(a);
            c.box.setPadding(Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
            c.bg = new android.graphics.drawable.GradientDrawable();
            c.bg.setCornerRadius(Ui.dp(a, 12));
            c.box.setBackground(c.bg);
            LinearLayout r1 = Ui.row(a);
            c.coords = Ui.number(a, 15, Ui.TEXT);
            r1.addView(c.coords, Ui.lp(0, WRAP, 1));
            c.tick = Ui.text(a, "", 15, Ui.ON_ACCENT, true);
            c.tick.setGravity(Gravity.CENTER);
            c.tickBg = new android.graphics.drawable.GradientDrawable();
            c.tickBg.setCornerRadius(Ui.dp(a, 8));
            c.tick.setBackground(c.tickBg);
            r1.addView(c.tick, Ui.lpMargin(Ui.dp(a, 28), Ui.dp(a, 28), 0, Ui.dp(a, 4), 0, 0, 0));
            c.box.addView(r1);
            LinearLayout r2 = Ui.row(a);
            c.sub = Ui.text(a, "", 12, Ui.SUB, false);
            c.sub.setSingleLine(true);
            c.sub.setEllipsize(TextUtils.TruncateAt.END);
            r2.addView(c.sub, Ui.lp(0, WRAP, 1));
            c.help = Ui.text(a, "?", 13, Ui.ON_ACCENT, true);
            c.help.setGravity(Gravity.CENTER);
            c.help.setIncludeFontPadding(false);
            c.help.setBackground(Ui.box(a, Ui.ACCENT, 11, 0));
            r2.addView(c.help, Ui.lpMargin(Ui.dp(a, 28), Ui.dp(a, 22), 0, Ui.dp(a, 4), 0, 0, 0));
            c.box.addView(r2, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(a, 4), 0, 0));
            c.box.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    openPoint(c.index);
                }
            });
            c.box.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) {
                    togglePoint(c.index);
                    return true;
                }
            });
            c.tick.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    togglePoint(c.index);
                }
            });
            c.help.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Walker w = store.walker;
                    if (w == null || c.index < 0 || c.index >= w.size()) return;
                    Pt p = w.at(c.index);
                    showDetail(p, w.isDone(c.index), p.where == null ? null : L.f("อยู่ใน %s", "Inside %s", "位于 %s", p.where));
                }
            });
            return c;
        }

        public View getView(final int pos, View convert, ViewGroup parent) {
            final MainActivity a = MainActivity.this;
            Cell[] cells = convert == null ? null : (Cell[]) convert.getTag();
            if (cells == null || cells.length != listCols) {
                LinearLayout row = Ui.row(a);
                row.setPadding(0, 0, 0, Ui.dp(a, 8));
                cells = new Cell[listCols];
                for (int k = 0; k < listCols; k++) {
                    cells[k] = makeCell();
                    row.addView(cells[k].box, Ui.lpMargin(0, WRAP, 1, k == 0 ? 0 : Ui.dp(a, 8), 0, 0, 0));
                }
                row.setTag(cells);
                convert = row;
            }
            Walker w = store.walker;
            int line = Math.max(1, Ui.dp(a, 1));
            for (int k = 0; k < listCols; k++) {
                Cell c = cells[k];
                int at = pos * listCols + k;
                if (w == null || at >= listRows.size()) {
                    c.box.setVisibility(View.INVISIBLE);
                    c.index = -1;
                    continue;
                }
                int i = listRows.get(at);
                Pt p = w.at(i);
                boolean done = w.isDone(i), cur = i == w.index();
                int col = Ui.catColor(p.cat);
                c.index = i;
                c.box.setVisibility(View.VISIBLE);
                if (c.cat != p.cat || c.iconDone != done) {
                    Ui.catIcon(c.coords, p.cat, 15, done ? Ui.GREEN : col);
                    c.cat = p.cat;
                    c.iconDone = done;
                }
                c.coords.setText(p.x + ", " + p.y);
                c.coords.setTextColor(done ? Ui.GREEN : Ui.TEXT);
                c.sub.setText((i + 1) + (p.hasZ ? "   " + L.t("สูง", "H", "高") + " " + p.z : "")
                        + (cur ? "   " + L.t("กำลังดู", "viewing", "正在看") : "") + (p.title != null ? "   " + p.title : ""));
                c.sub.setTextColor(done ? Ui.tint(Ui.GREEN, 0xCC) : cur ? Ui.ACCENT : Ui.SUB);
                // กรอบ: เขียว = เก็บแล้ว · สีหลัก = จุดปัจจุบัน · ไม่งั้นสีของชนิดจุดแบบจาง
                c.bg.setColor(done ? 0xFF0D2219 : Ui.CARD);
                c.bg.setStroke(cur && !done ? line * 2 : line, done ? Ui.GREEN : cur ? Ui.ACCENT : Ui.tint(col, 0x66));
                c.tick.setText(done ? "✓" : "");
                c.tickBg.setColor(done ? Ui.GREEN : 0x00000000);
                c.tickBg.setStroke(done ? 0 : line, Ui.LINE);
                c.help.setVisibility(p.more ? View.VISIBLE : View.GONE);
            }
            return convert;
        }
    }

    private static final class Cell {
        LinearLayout box;
        TextView coords, sub, tick, help;
        android.graphics.drawable.GradientDrawable bg, tickBg;
        int index = -1;
        int cat = -1;
        boolean iconDone;
    }

    // ═════════ กล่องโต้ตอบ ═════════

    private EditText field(String hint, int inputType) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(inputType);
        e.setSingleLine(true);
        return e;
    }

    private static String cancel() {
        return L.t("ยกเลิก", "Cancel", "取消");
    }

    private void showNear() {
        final Walker w = store.walker;
        if (w == null) return;
        LinearLayout v = Ui.col(this);
        int pad = Ui.dp(this, 22);
        v.setPadding(pad, Ui.dp(this, 8), pad, 0);
        v.addView(Ui.text(this, L.t("ดูพิกัดของตัวละครในเกม แล้วพิมพ์เลขสองตัวแรก", "Look at your character's coordinates in the game and type the first two numbers",
                "查看游戏中角色的坐标，输入前两个数字"), 14, Ui.SUB, false));
        LinearLayout r = Ui.row(this);
        final EditText ex = field("x", InputType.TYPE_CLASS_NUMBER);
        final EditText ey = field("y", InputType.TYPE_CLASS_NUMBER);
        r.addView(ex, Ui.lp(0, WRAP, 1));
        r.addView(ey, Ui.lpMargin(0, WRAP, 1, Ui.dp(this, 12), 0, 0, 0));
        v.addView(r);
        final AlertDialog d = new AlertDialog.Builder(this).setTitle(L.t("เริ่มจากจุดใกล้ตัว", "Start near me", "从附近开始")).setView(v)
                .setPositiveButton(L.t("ไปจุดใกล้สุด", "Go to nearest", "前往最近的点"), null).setNegativeButton(cancel(), null).create();
        // เปิดมาพิมพ์ได้เลย ไม่ต้องแตะช่องก่อน
        ex.requestFocus();
        if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface di) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    public void onClick(View b) {
                        int x, y;
                        try {
                            x = Integer.parseInt(ex.getText().toString().trim());
                            y = Integer.parseInt(ey.getText().toString().trim());
                        } catch (NumberFormatException e) {
                            toast(L.t("พิมพ์ตัวเลขให้ครบทั้ง x และ y", "Type numbers for both x and y", "请输入 x 和 y 两个数字"));
                            return;
                        }
                        if (w.jumpNear(x, y)) store.changed();
                        else toast(L.t("ไม่มีจุดที่ยังไม่เก็บแล้ว", "No uncollected points left", "没有未收集的点了"));
                        d.dismiss();
                    }
                });
            }
        });
        d.show();
    }

    /** พิมพ์ลำดับจุดที่จะไปดู (1 ถึงจำนวนจุดที่บัญชีนี้เห็นตามตัวกรอง) บอกจำนวนจุดที่ล็อกไว้ด้วย */
    private void showJump() {
        final Walker w = store.walker;
        if (w == null || w.count() <= 0) return;
        final int n = w.count();
        LinearLayout v = Ui.col(this);
        int pad = Ui.dp(this, 22);
        v.setPadding(pad, Ui.dp(this, 8), pad, 0);
        v.addView(Ui.text(this, L.f("พิมพ์ลำดับจุดที่จะดู 1 ถึง %d", "Type the point number to view, 1 to %d", "输入要查看的点位序号，1 到 %d", n)
                + (w.hasLock() ? "\n" + Ui.lockLine(w.city.hidden) + " " + Ui.lockWho() : ""), 14, Ui.SUB, false));
        final EditText en = field(String.valueOf(Math.max(1, Math.min(n, w.position()))), InputType.TYPE_CLASS_NUMBER);
        v.addView(en);
        final AlertDialog d = new AlertDialog.Builder(this).setTitle(L.t("ไปจุดที่", "Go to point", "跳到指定点")).setView(v)
                .setPositiveButton(L.t("ไป", "Go", "前往"), null).setNegativeButton(cancel(), null).create();
        en.requestFocus();
        if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface di) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    public void onClick(View b) {
                        int k = 0;
                        try {
                            k = Integer.parseInt(en.getText().toString().trim());
                        } catch (NumberFormatException e) {
                            k = 0;
                        }
                        if (!w.goToPosition(k)) {
                            toast(L.f("พิมพ์เลข 1 ถึง %d", "Enter a number from 1 to %d", "请输入 1 到 %d", n));
                            return;
                        }
                        store.changed();
                        d.dismiss();
                    }
                });
            }
        });
        d.show();
    }

    private static String helpText() {
        return L.t(
                "1. กด เปิดปุ่มลอย แล้วสลับไปที่เกม จะมีปุ่มกลมเล็ก ๆ ลอยอยู่บนจอ ลากไปวางตรงไหนก็ได้\n"
                + "2. เลขในปุ่มกลมคือพิกัดจุดถัดไป เรียงเป็น x, y และความสูง\n"
                + "3. เก็บได้แล้ว กดค้างที่ปุ่มกลม 1.5 วินาที จะมีเส้นเขียววิ่งรอบวง ครบแล้วปุ่มเปลี่ยนเป็นจุดถัดไปทันที\n"
                + "4. ติ๊กผิด แตะปุ่มกลมให้กางแผ่นเล็ก กดลูกศรซ้ายกลับไปจุดนั้น แล้วกดปุ่ม เก็บแล้ว ซ้ำ\n"
                + "5. ลูกศรซ้ายขวาใช้เลื่อนดูจุดก่อนหน้ากับถัดไป ไม่แตะเครื่องหมายเก็บแล้ว\n"
                + "6. จุดไหนมีเครื่องหมาย ? แปลว่ามีวิธีทำหรือต้องทำอะไรก่อน แตะ ? เพื่ออ่านรายละเอียดพร้อมภาพประกอบ\n"
                + "7. อยากดูจุดลำดับไหน แตะปุ่ม จุดที่ แล้วพิมพ์เลขลำดับ\n"
                + "8. สลับโหมดได้ที่ปุ่ม จุดปริศนา กับ ของสะสม (จุดเก็บของสะสมประจำแมพ) ความคืบหน้าสองโหมดแยกกัน\n"
                + "9. ดูหลายจุด แสดงทุกจุดเป็นการ์ด บอกว่าจุดไหนเก็บแล้ว (กรอบเขียว) แตะการ์ดเพื่อไปดูจุดนั้น\n"
                + "10. เริ่มกลางทางได้ กด เริ่มจากจุดใกล้ตัว แล้วพิมพ์พิกัดที่ตัวละครยืนอยู่\n"
                + "11. ปุ่มกลมเป็นรูปหีบสีเทาติดกุญแจ = จุดที่เหลือถูกล็อก สำหรับสมาชิกกิลด์ หรือผู้สนับสนุนรายเดือน\n"
                + "12. เข้าสู่ระบบแล้วเปิดซิงก์ได้ที่ปุ่ม บัญชี จุดที่ติ๊กในแอปกับในเว็บจะตรงกัน เครื่องหมายเดิมในเครื่องไม่หาย ปิดได้ทุกเมื่อ\n\n"
                + "สีกรอบ: ทอง หีบ, ฟ้า ปริศนา, แดง มอนสเตอร์, ม่วง ของสะสม, เขียว เก็บแล้ว\n"
                + "แผนที่ย่อ: วงใหญ่คือจุดเป้าหมาย จุดสีฟ้าอมเขียวคือตำแหน่งล่าสุดของตัวละคร",
                "1. Tap Open bubble, then switch to the game. A small round button floats on the screen. Drag it anywhere.\n"
                + "2. The numbers in the bubble are the next point's coordinates: x, y and height.\n"
                + "3. Once you have collected it, hold the bubble for 1.5 seconds. A green line runs around the ring, then the bubble moves to the next point.\n"
                + "4. Marked the wrong one? Tap the bubble to open the small panel, press the left arrow to go back, then press Collected again.\n"
                + "5. The left and right arrows only browse points. They never change the collected marks.\n"
                + "6. A ? mark means the point has a how-to or something to do first. Tap ? to read the details with pictures.\n"
                + "7. To view a specific point, tap the Point button and type its number.\n"
                + "8. Switch modes with Exploration and Collectibles (map collectible pickup spots). Progress is kept separately.\n"
                + "9. All points shows every point as a card. Green frame = collected. Tap a card to go to that point.\n"
                + "10. Start mid-route: tap Start near me and type your character's coordinates.\n"
                + "11. A grey chest with a padlock = the remaining points are locked, for guild members or monthly supporters.\n"
                + "12. Signed in? Turn on sync from the Account button. Marks in the app and on the website then match. Marks already on the device are kept, and you can turn it off any time.\n\n"
                + "Frame colours: gold chest, blue puzzle, red monster, violet collectible, green collected.\n"
                + "Mini map: the big ring is the target, the teal dot is your character's last position.",
                "1. 点 开启悬浮球，然后切换到游戏。屏幕上会出现一个小圆形按钮，可拖到任意位置。\n"
                + "2. 悬浮球里的数字是下一个点的坐标：x、y 和高度。\n"
                + "3. 收集到后长按悬浮球 1.5 秒，绿线绕圈跑完后会立即切换到下一个点。\n"
                + "4. 标记错了？点悬浮球展开小面板，按左箭头回到该点，再按一次 已收集。\n"
                + "5. 左右箭头只用于浏览点位，不会改变已收集标记。\n"
                + "6. 带 ? 的点表示有方法说明或需要先做某事，点 ? 查看详情和配图。\n"
                + "7. 想看第几个点，点 第几点 按钮并输入序号。\n"
                + "8. 用 探索点 和 收集品（地图收集品拾取点）按钮切换模式，两种模式的进度分开保存。\n"
                + "9. 全部点位 以卡片显示所有点，绿色边框为已收集，点卡片前往该点。\n"
                + "10. 可以从中途开始：点 从附近开始，输入角色所在坐标。\n"
                + "11. 悬浮球显示带锁的灰色宝箱 = 剩余的点已锁定，仅限帮会成员或月度赞助者。\n"
                + "12. 登录后可在 账号 按钮中开启同步，应用和网站上的标记会保持一致。设备上已有的标记不会丢失，可随时关闭。\n\n"
                + "边框颜色：金色宝箱，蓝色谜题，红色怪物，紫色收集品，绿色已收集。\n"
                + "小地图：大圆圈是目标点，青色圆点是角色最后的位置。");
    }

    private void showMore() {
        final Walker w = store.walker;
        if (w == null) return;
        final String[] items = {
            L.t("อัปเดตข้อมูลเมืองนี้จากเว็บ", "Update this map from the website", "从网站更新此地图"),
            L.t("กลับด้านบนล่างของแผนที่ย่อ", "Flip the mini map vertically", "上下翻转小地图"),
            L.t("ล้างความคืบหน้าของเมืองนี้", "Clear this map's progress", "清除此地图的进度"),
            L.t("ภาษา", "Language", "语言") + " (" + L.label(L.get()) + ")",
            L.t("วิธีใช้", "How to use", "使用方法"),
        };
        String when = new java.text.SimpleDateFormat("d/M/yyyy HH:mm", java.util.Locale.US).format(new java.util.Date(w.city.fetchedAt));
        new AlertDialog.Builder(this).setTitle(L.f("ข้อมูลเมืองนี้ ณ %s", "Map data as of %s", "地图数据时间 %s", when))
                .setItems(items, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface di, int which) {
                if (which == 0) {
                    toast(L.t("กำลังโหลดจากเว็บ", "Loading from the website", "正在从网站加载"));
                    fetchCity(w.city.id, true);
                } else if (which == 1) {
                    boolean f = !store.prefs.getBoolean("flipY", false);
                    store.prefs.edit().putBoolean("flipY", f).apply();
                    render();
                } else if (which == 2) {
                    String mode = w.city.collectMode ? modeCollect() : modeExplore();
                    new AlertDialog.Builder(MainActivity.this).setTitle(L.t("ล้างความคืบหน้า", "Clear progress", "清除进度"))
                            .setMessage(L.f("เครื่องหมายเก็บแล้วของ %s (%s) จะหายทั้งหมด", "All collected marks of %s (%s) will be removed",
                                    "%s（%s）的所有已收集标记将被清除", w.city.name, mode))
                            .setPositiveButton(L.t("ล้าง", "Clear", "清除"), new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d2, int x) {
                                    store.resetProgress();
                                }
                            }).setNegativeButton(cancel(), null).show();
                } else if (which == 3) {
                    showLangDialog();
                } else {
                    new AlertDialog.Builder(MainActivity.this).setTitle(L.t("วิธีใช้", "How to use", "使用方法")).setMessage(helpText())
                            .setPositiveButton(L.t("ปิด", "Close", "关闭"), null).show();
                }
            }
        }).show();
    }

    private void showAccount() {
        if (!store.loggedIn()) {
            showLogin();
            return;
        }
        new AlertDialog.Builder(this).setTitle(store.username())
                .setMessage(L.t("ระดับ", "Level", "等级") + " " + Store.roleLabel(store.role()) + "\n"
                        + L.t("ซิงก์เครื่องหมายเก็บแล้ว", "Sync collected marks", "同步已收集标记") + ": " + syncStatusText())
                .setPositiveButton(L.t("ปิด", "Close", "关闭"), null)
                .setNeutralButton(L.t("ซิงก์", "Sync", "同步"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        showSyncMenu();
                    }
                })
                .setNegativeButton(L.t("ออกจากระบบ", "Log out", "退出登录"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        store.io(new Runnable() {
                            public void run() {
                                store.api.logout();
                                store.ui(new Runnable() {
                                    public void run() {
                                        store.clearLogin();
                                        toast(L.t("ออกจากระบบแล้ว", "Logged out", "已退出登录"));
                                        afterAuthChange();
                                    }
                                });
                            }
                        });
                    }
                }).show();
    }

    // ═════════ ซิงก์เครื่องหมายเก็บแล้วกับบัญชี ═════════

    /** สถานะการซิงก์เป็นข้อความสั้น ๆ สำหรับหน้าบัญชี */
    private String syncStatusText() {
        if (store.syncMode() != Store.SYNC_ON) return L.t("ปิดอยู่", "Off", "已关闭");
        int n = store.syncPending();
        String wait = n > 0 ? L.f(", รอส่ง %d รายการ", ", %d waiting to send", "，待发送 %d 项", n) : "";
        if (store.syncBusy()) return L.t("กำลังซิงก์", "Syncing", "正在同步");
        int err = store.syncError();
        if (err == TickEngine.AUTH) return L.t("ต้องเข้าสู่ระบบใหม่", "Please sign in again", "请重新登录") + wait;
        if (err == TickEngine.FULL) return L.t("บัญชีมีเครื่องหมายเกินเพดาน", "The account has too many marks", "账号标记数量已达上限") + wait;
        if (err == TickEngine.OLD) return L.t("แอปรุ่นนี้เก่าเกินไป กรุณาอัปเดต", "This app version is too old, please update", "应用版本过旧，请更新") + wait;
        if (err == TickEngine.NET || err == TickEngine.RATE) {
            return L.t("ต่อเว็บไม่ได้ จะลองใหม่เอง", "Cannot reach the website, will retry", "无法连接网站，将自动重试") + wait;
        }
        long last = store.syncLast();
        if (last == 0) return L.t("เปิดอยู่", "On", "已开启") + wait;
        String at = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(new java.util.Date(last));
        return L.f("เปิดอยู่ ล่าสุด %s", "On, last synced %s", "已开启，上次同步 %s", at) + wait;
    }

    /** ล็อกอินอยู่และยังไม่เคยเลือก = ถามครั้งเดียว ไม่เปิดเองโดยที่ผู้ใช้ไม่ได้เลือก (หน้าแนะนำแอปบอกไว้ว่าความคืบหน้าอยู่ในเครื่อง) */
    private void maybeAskSync() {
        if (askedSync || !store.loggedIn() || store.syncMode() != Store.SYNC_ASK || isFinishing()) return;
        askedSync = true;
        showSyncAsk();
    }

    private void showSyncAsk() {
        new AlertDialog.Builder(this).setTitle(L.t("ซิงก์เครื่องหมายเก็บแล้วกับบัญชี", "Sync collected marks with your account", "将已收集标记与账号同步"))
                .setMessage(L.t(
                        "เปิดแล้ว จุดที่ติ๊กในแอปกับในเว็บ jomyutguide.com จะตรงกันทุกเครื่องที่ใช้บัญชีนี้\n\n"
                        + "- เครื่องหมายที่มีอยู่ในเครื่องนี้ไม่หาย จะถูกรวมกับของบนบัญชี\n"
                        + "- ส่งเฉพาะรหัสของจุดที่ติ๊ก ผูกกับบัญชีของคุณ ไม่มีข้อมูลอื่นของเครื่อง\n"
                        + "- ปิดได้ทุกเมื่อที่ปุ่ม บัญชี",
                        "When on, the points you mark in the app and on jomyutguide.com match on every device signed in to this account.\n\n"
                        + "- Marks already on this device are kept and merged with the account.\n"
                        + "- Only the codes of the points you marked are sent, tied to your account. Nothing else from the device.\n"
                        + "- You can turn it off any time from the Account button.",
                        "开启后，在应用和 jomyutguide.com 网站上标记的点会在登录此账号的所有设备上保持一致。\n\n"
                        + "- 本设备已有的标记不会丢失，会与账号中的标记合并。\n"
                        + "- 只发送已标记点的编号，并与你的账号关联，不含设备的其他信息。\n"
                        + "- 可随时在 账号 按钮中关闭。"))
                .setPositiveButton(L.t("เปิดซิงก์", "Turn on sync", "开启同步"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        store.setSyncMode(Store.SYNC_ON);
                        toast(L.t("เปิดซิงก์แล้ว กำลังรวมเครื่องหมายกับบัญชี", "Sync is on, merging marks with your account", "已开启同步，正在与账号合并标记"));
                    }
                })
                .setNegativeButton(L.t("ไม่ใช้", "Not now", "暂不使用"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        store.setSyncMode(Store.SYNC_OFF);
                    }
                }).show();
    }

    private void showSyncMenu() {
        if (!store.loggedIn()) return;
        if (store.syncMode() != Store.SYNC_ON) {
            showSyncAsk();
            return;
        }
        final String[] items = {
            L.t("ซิงก์ตอนนี้", "Sync now", "立即同步"),
            L.t("ปิดซิงก์บนเครื่องนี้", "Turn off sync on this device", "在此设备上关闭同步"),
        };
        new AlertDialog.Builder(this).setTitle(L.t("ซิงก์เครื่องหมายเก็บแล้ว", "Sync collected marks", "同步已收集标记") + ": " + syncStatusText())
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            store.syncNow();
                            toast(L.t("กำลังซิงก์", "Syncing", "正在同步"));
                        } else {
                            store.setSyncMode(Store.SYNC_OFF);
                            toast(L.t("ปิดซิงก์แล้ว เครื่องหมายในเครื่องนี้ยังอยู่ครบ", "Sync is off, the marks on this device are all kept",
                                    "已关闭同步，本设备上的标记全部保留"));
                        }
                    }
                }).show();
    }

    private void showLogin() {
        LinearLayout v = Ui.col(this);
        int pad = Ui.dp(this, 22);
        v.setPadding(pad, Ui.dp(this, 8), pad, 0);
        final TextView hint = Ui.text(this, L.t("ใช้บัญชีเดียวกับเว็บ jomyutguide.com ถ้ายังไม่มีให้สมัครบนเว็บก่อน",
                "Use the same account as jomyutguide.com. No account yet? Sign up on the website first.",
                "使用与 jomyutguide.com 相同的账号。还没有账号请先在网站注册。"), 13, Ui.SUB, false);
        v.addView(hint);
        final EditText user = field(L.t("ชื่อผู้ใช้", "Username", "用户名"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        final EditText pass = field(L.t("รหัสผ่าน", "Password", "密码"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final EditText code = field(L.t("รหัส 6 หลัก", "6-digit code", "6 位验证码"), InputType.TYPE_CLASS_NUMBER);
        code.setVisibility(View.GONE);
        v.addView(user);
        v.addView(pass);
        v.addView(code);
        final TextView msg = Ui.text(this, "", 13, Ui.RED, false);
        v.addView(msg, Ui.lpMargin(MATCH, WRAP, 0, 0, Ui.dp(this, 6), 0, 0));

        final String login = L.t("เข้าสู่ระบบ", "Log in", "登录");
        final AlertDialog d = new AlertDialog.Builder(this).setTitle(login).setView(v)
                .setPositiveButton(login, null).setNegativeButton(cancel(), null).create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface di) {
                final TextView ok = d.getButton(AlertDialog.BUTTON_POSITIVE);
                ok.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View b) {
                        final boolean second = code.getVisibility() == View.VISIBLE;
                        final String u = user.getText().toString().trim();
                        final String pw = pass.getText().toString();
                        final String cd = code.getText().toString().trim();
                        if (second ? !cd.matches("\\d{6}") : (u.isEmpty() || pw.isEmpty())) {
                            msg.setTextColor(Ui.RED);
                            msg.setText(second ? L.t("พิมพ์รหัสให้ครบ 6 หลัก", "Type all 6 digits", "请输入完整的 6 位验证码")
                                    : L.t("พิมพ์ชื่อผู้ใช้และรหัสผ่านให้ครบ", "Type both username and password", "请输入用户名和密码"));
                            return;
                        }
                        ok.setEnabled(false);
                        msg.setTextColor(Ui.SUB);
                        msg.setText(L.t("กำลังตรวจสอบ", "Checking", "正在验证"));
                        store.io(new Runnable() {
                            public void run() {
                                final Api.LoginResult r = second ? store.api.verify(cd) : store.api.login(u, pw);
                                store.ui(new Runnable() {
                                    public void run() {
                                        ok.setEnabled(true);
                                        if (r.state == Api.LoginResult.OK) {
                                            pass.setText("");
                                            store.setLogin(r.username, r.role);
                                            if (d.isShowing()) d.dismiss();
                                            toast(L.f("เข้าสู่ระบบแล้ว ระดับ %s", "Logged in, level %s", "已登录，等级 %s", Store.roleLabel(r.role)));
                                            afterAuthChange();
                                            askedSync = false;
                                            maybeAskSync();
                                        } else if (r.state == Api.LoginResult.NEED_CODE) {
                                            pass.setText("");
                                            user.setVisibility(View.GONE);
                                            pass.setVisibility(View.GONE);
                                            code.setVisibility(View.VISIBLE);
                                            code.requestFocus();
                                            hint.setText(L.t("บัญชีนี้เปิดยืนยันตัวตน 2 ชั้น พิมพ์รหัส 6 หลักจากแอปยืนยันตัวตน",
                                                    "This account uses two-step verification. Type the 6-digit code from your authenticator app.",
                                                    "此账号已开启两步验证，请输入验证器应用中的 6 位验证码"));
                                            ok.setText(L.t("ยืนยัน", "Verify", "验证"));
                                            msg.setText("");
                                        } else {
                                            msg.setTextColor(Ui.RED);
                                            msg.setText(r.message == null ? L.t("เข้าสู่ระบบไม่สำเร็จ", "Login failed", "登录失败") : r.message);
                                        }
                                    }
                                });
                            }
                        });
                    }
                });
            }
        });
        d.show();
    }

    // ═════════ ปุ่มลอย ═════════

    private void startOverlayFlow() {
        if (store.walker == null) return;
        if (!Settings.canDrawOverlays(this)) {
            new AlertDialog.Builder(this).setTitle(L.t("ขอสิทธิ์แสดงทับแอปอื่น", "Permission to display over other apps", "需要显示在其他应用上层的权限"))
                    .setMessage(L.t("ปุ่มลอยเป็นปุ่มกลมเล็ก ๆ ที่แสดงพิกัดบนจอเกม ไม่ต้องสลับแอปไปมา\n\nกด ไปตั้งค่า แล้วเปิดสวิตช์ของแอปนี้ จากนั้นกดย้อนกลับมา",
                            "The floating bubble is a small round button that shows coordinates over the game, so you do not have to switch apps.\n\n"
                            + "Tap Go to settings, turn on the switch for this app, then come back.",
                            "悬浮球是一个显示坐标的小圆形按钮，悬浮在游戏画面上，无需来回切换应用。\n\n点 前往设置，打开本应用的开关，然后返回。"))
                    .setPositiveButton(L.t("ไปตั้งค่า", "Go to settings", "前往设置"), new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            pendingOverlay = true;
                            try {
                                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                            } catch (ActivityNotFoundException e) {
                                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
                            }
                        }
                    }).setNegativeButton(cancel(), null).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && !askedNotif
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askedNotif = true;
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 7);
            return;
        }
        launchOverlay();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == 7) launchOverlay(); // ไม่อนุญาตแจ้งเตือนก็ยังใช้ปุ่มลอยได้
    }

    /** เปิดปุ่มลอย แล้วพับแอปลงไปเลย ผู้ใช้จะกลับไปอยู่ที่เกม (หรือหน้าที่เปิดก่อนหน้า) พร้อมปุ่มกลมบนจอ */
    private void launchOverlay() {
        Intent i = new Intent(this, OverlayService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
        toast(L.t("เปิดปุ่มลอยแล้ว กดค้างที่ปุ่ม 1.5 วินาทีเมื่อเก็บจุดนั้นได้", "Bubble is on. Hold it for 1.5 seconds when you have collected that point.",
                "悬浮球已开启。收集到该点后长按悬浮球 1.5 秒。"));
        moveTaskToBack(true);
    }
}
