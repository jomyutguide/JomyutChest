package com.jomyutguide.walker;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.jomyutguide.walker.core.Api;
import com.jomyutguide.walker.core.CityData;
import com.jomyutguide.walker.core.L;
import com.jomyutguide.walker.core.Transform;
import com.jomyutguide.walker.core.Walker;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * ของกลางของแอป: รายชื่อเมือง ข้อมูลจุด ความคืบหน้า สถานะล็อกอิน
 * หน้าจอหลักกับแถบลอยใช้ตัวเดียวกัน (อยู่ในโปรเซสเดียวกัน) จึงเห็นสถานะตรงกันเสมอ
 *
 * 🔒 แอปไม่ตัดสินสิทธิ์เอง: ชุดเริ่มต้นในแอป = ที่คนทั่วไปเห็นบนเว็บ ที่เหลือมาจากเว็บตามบัญชีที่ล็อกอิน
 */
final class Store {
    private static final long STALE_MS = 7L * 24 * 3600 * 1000;
    private static Store inst;

    static synchronized Store get(Context c) {
        if (inst == null) inst = new Store(c.getApplicationContext());
        return inst;
    }

    static final class CityInfo {
        String id;
        /** ชื่อเมืองสามภาษา (ช่องอังกฤษกับจีนว่างได้ ถ้าชุดเริ่มต้นทำจากเว็บรุ่นที่ยังไม่ส่งมา) */
        String nameTh, nameEn, nameZh;
        int total;
        int seedCount;
        /** จำนวนจุดเก็บของสะสมของเมืองนี้ (0 = ยังไม่มี) */
        int colCount;

        /** ชื่อตามภาษาที่เลือกอยู่ ไม่มีชื่อภาษานั้น = ชื่อไทย */
        String name() {
            return name(L.get());
        }

        String name(int lang) {
            String n = lang == L.EN ? nameEn : lang == L.ZH ? nameZh : nameTh;
            return n == null || n.isEmpty() ? nameTh : n;
        }
    }

    final Context app;
    final SharedPreferences prefs;
    final Api api = new Api(Api.LIVE);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<Runnable> listeners = new ArrayList<Runnable>();
    private List<CityInfo> cities;
    /** เมืองที่กำลังเดินเก็บอยู่ (null = ยังไม่ได้เลือก) */
    Walker walker;
    /** ข้อมูลเต็มของเมืองที่กำลังเดินเก็บ (walker.city อาจเป็นมุมมองโหมดของสะสม ไม่ใช่ตัวนี้) */
    CityData data;

    /** โหมดของแต่ละเมือง: จุดปริศนา (หีบ ปริศนา มอนสเตอร์) หรือ จุดเก็บของสะสมประจำแมพ */
    static final int MODE_EXPLORE = 0, MODE_COLLECT = 1;
    /** ต่อท้ายคีย์ที่เก็บลงเครื่องของโหมดของสะสม ความคืบหน้าสองโหมดแยกกัน */
    private static final String COL = "#c";
    private volatile boolean keyReady;

    /**
     * ของที่บันทึกลงเครื่องไปแล้วของตัวเดินเก็บปัจจุบัน ใช้ข้ามการเขียนซ้ำ
     * เดิมทุกครั้งที่กดอะไรก็ตาม (แม้แค่เลื่อนดู) สร้างรายการคีย์ทั้งเมืองใหม่สองชุดแล้วเขียนทุกช่อง ตอนนี้เขียนเฉพาะช่องที่ค่าเปลี่ยน
     */
    private Walker savedFor;
    private int savedDoneVer, savedMask;
    private String savedCur, savedRef;
    /** คีย์เก็บแล้วที่จดไว้แต่ไม่อยู่ในชุดจุดปัจจุบัน (เช่นจุดของสมาชิกตอนออกจากระบบ) ต้องเขียนกลับไปด้วยเสมอ คิดครั้งเดียวตอนเปิดเมือง */
    private List<String> foreignDone = new ArrayList<String>();
    private boolean sessionChecked;

    private Store(Context app) {
        this.app = app;
        this.prefs = app.getSharedPreferences("walker", Context.MODE_PRIVATE);
        // ภาษาของแอป: ผู้ใช้เลือกเอง จำไว้ในเครื่อง เริ่มต้นเป็นไทยเหมือนเว็บ (ไม่ตามภาษาของเครื่อง)
        L.set(prefs.getInt("lang", L.TH));
        api.session = prefs.getString("session", null);
        // กุญแจเซ็นคำขอ: ให้ประตูของแอปบนเว็บรู้ว่าคำขอมาจากแอปตัวจริง (ดู AppKey)
        api.appVersion = BuildSecret.VERSION;
    }

    // ───────── เธรด ─────────

    void io(Runnable r) {
        io.execute(r);
    }

    void ui(Runnable r) {
        main.post(r);
    }

    void listen(Runnable r) {
        if (!listeners.contains(r)) listeners.add(r);
    }

    void unlisten(Runnable r) {
        listeners.remove(r);
    }

    /** เรียกหลังสถานะเดินเก็บเปลี่ยน: บันทึกลงเครื่อง แล้วบอกทุกหน้าจอให้วาดใหม่ */
    void changed() {
        if (walker != null) save(walker);
        for (Runnable r : new ArrayList<Runnable>(listeners)) r.run();
    }

    // ───────── รายชื่อเมือง ─────────

    List<CityInfo> cities() {
        if (cities != null) return cities;
        List<CityInfo> out = new ArrayList<CityInfo>();
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(app.getAssets().open("cities.tsv"), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                String[] f = line.split("\t");
                if (f.length < 4) continue;
                CityInfo c = new CityInfo();
                c.id = f[0];
                c.nameTh = f[1];
                c.total = Integer.parseInt(f[2]);
                c.seedCount = Integer.parseInt(f[3]);
                if (f.length > 4) c.colCount = Integer.parseInt(f[4]);
                if (f.length > 5) c.nameEn = f[5];
                if (f.length > 6) c.nameZh = f[6];
                out.add(c);
            }
            r.close();
        } catch (IOException e) {
            // ไม่มีรายชื่อ = หน้าเลือกเมืองว่าง ผู้ใช้เห็นข้อความแจ้งที่หน้านั้น
        } catch (NumberFormatException e) {
            out.clear();
        }
        cities = out;
        return out;
    }

    CityInfo info(String id) {
        for (CityInfo c : cities()) if (c.id.equals(id)) return c;
        return null;
    }

    // ───────── บัญชี ─────────

    String username() {
        return prefs.getString("username", null);
    }

    String role() {
        return prefs.getString("role", null);
    }

    boolean loggedIn() {
        return api.session != null && username() != null;
    }

    /** ป้ายที่ใช้เทียบกับแคช: ไม่ล็อกอิน = public ไม่งั้นใช้ชื่อระดับจากเว็บตรง ๆ */
    String fetchAs() {
        String r = role();
        return loggedIn() && r != null ? r : "public";
    }

    static String roleLabel(String role) {
        if ("admin".equals(role)) return L.t("แอดมิน", "Admin", "管理员");
        if ("guild".equals(role)) return L.t("สมาชิกกิลด์", "Guild member", "帮会成员");
        if ("member".equals(role)) return L.t("สมาชิก", "Member", "会员");
        return role == null ? "" : role;
    }

    // ───────── ภาษา ─────────

    /**
     * เปลี่ยนภาษาของแอป (เจ้าของสั่ง 4 ธ.ค. 2026 "App ต้องเลือก 3 ภาษาได้ด้วย เหมือนเว็บ")
     * ข้อความของหน้าจอเปลี่ยนทันที เมืองที่เปิดอยู่สลับเป็นชุดของภาษานั้นจากในเครื่อง (แคช ไม่งั้นชุดเริ่มต้น)
     * ความคืบหน้ากับจุดที่ดูอยู่ไม่หาย เพราะจำด้วยคีย์ของจุด ไม่ขึ้นกับภาษา ผู้เรียกสั่งดึงจากเว็บต่อเองถ้า needsFetch
     */
    void setLang(int lang) {
        lang = L.norm(lang);
        if (lang == L.get()) return;
        if (walker != null) save(walker);
        L.set(lang);
        prefs.edit().putInt("lang", lang).apply();
        if (data != null) {
            CityData c = loadLocal(data.id);
            if (c != null) {
                openWalker(c); // บอกทุกหน้าจอเองข้างใน
                return;
            }
        }
        changed();
    }

    void setLogin(String username, String role) {
        prefs.edit().putString("session", api.session).putString("username", username).putString("role", role).apply();
        purgeCaches();
    }

    void clearLogin() {
        api.session = null;
        prefs.edit().remove("session").remove("username").remove("role").apply();
        purgeCaches();
    }

    /** ลบข้อมูลจุดที่ดึงมาตามสิทธิ์เดิมทิ้ง (ความคืบหน้าไม่หาย เพราะจำด้วยคีย์ของจุด) */
    private void purgeCaches() {
        File[] fs = app.getFilesDir().listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.getName().startsWith("city-") && f.getName().endsWith(".bin")) f.delete();
        }
    }

    /**
     * เปิดแอปครั้งแรกของรอบนี้ ถามเว็บว่า session ยังใช้ได้และระดับยังเหมือนเดิมไหม
     * ถูกถอดสิทธิ์หรือหมดอายุ = ลบชุดที่เคยดึงไว้ กลับไปใช้ตามสิทธิ์ปัจจุบัน
     * ต่อเน็ตไม่ได้ = ไม่ทำอะไร ใช้ของในเครื่องต่อ
     */
    void checkSessionOnce(final Runnable onChange) {
        if (sessionChecked || !loggedIn()) return;
        sessionChecked = true;
        io(new Runnable() {
            public void run() {
                final Api.Me me;
                try {
                    me = api.me();
                } catch (IOException e) {
                    return;
                }
                ui(new Runnable() {
                    public void run() {
                        if (me.username == null) {
                            clearLogin();
                            onChange.run();
                        } else if (!me.username.equals(username()) || (me.role != null && !me.role.equals(role()))) {
                            setLogin(me.username, me.role);
                            onChange.run();
                        }
                    }
                });
            }
        });
    }

    // ───────── ข้อมูลจุด ─────────

    /** แคชแยกไฟล์ต่อภาษา (ไทยใช้ชื่อเดิม) สลับภาษาไปมาแล้วชุดตามสิทธิ์ของภาษาเดิมยังอยู่ ไม่ต้องต่อเน็ตใหม่ */
    private File cacheFile(String id, int lang) {
        return new File(app.getFilesDir(), "city-" + id + (lang == L.TH ? "" : "-" + L.code(lang)) + ".bin");
    }

    /** อ่านจากเครื่องเท่านั้น (แคชถ้าตรงกับบัญชีปัจจุบัน ไม่งั้นชุดเริ่มต้น) เร็ว เรียกบนเธรดหลักได้ */
    CityData loadLocal(String id) {
        int lang = L.get();
        File f = cacheFile(id, lang);
        if (f.isFile()) {
            CityData c = readBin(f);
            if (c != null && c.lang == lang && fetchAs().equals(c.fetchedAs)) return c;
            if (c == null) f.delete();
        }
        return seed(id, lang);
    }

    /**
     * ชุดเริ่มต้นที่มากับแอป (ชุดที่คนทั่วไปเห็นบนเว็บตอน build) ของภาษานั้น หรือ null
     * ไฟล์ของภาษาอังกฤษกับจีนชื่อ <เมือง>.en.bin กับ <เมือง>.zh.bin ไม่มี (แอปที่ build ก่อนมีสามภาษา) = ใช้ชุดไทยไปก่อน
     */
    private CityData seed(String id, int lang) {
        if (lang != L.TH) {
            CityData c = readAsset(id + "." + L.code(lang) + ".bin");
            if (c != null) return c;
        }
        return readAsset(id + ".bin");
    }

    private CityData readAsset(String name) {
        try {
            return CityData.read(new DataInputStream(new BufferedInputStream(app.getAssets().open(name))));
        } catch (IOException e) {
            return null;
        }
    }

    private static CityData readBin(File f) {
        InputStream in = null;
        try {
            in = new BufferedInputStream(new FileInputStream(f));
            return CityData.read(new DataInputStream(in));
        } catch (IOException e) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) { }
        }
    }

    /** ควรดึงจากเว็บใหม่ไหม: ดึงมาด้วยสิทธิ์คนละระดับ หรือเก่าเกิน 7 วัน */
    boolean needsFetch(CityData c) {
        if (c == null) return true;
        if (!fetchAs().equals(c.fetchedAs)) return true;
        if (c.lang != L.get()) return true; // ในเครื่องมีแต่ชุดของภาษาอื่น
        return System.currentTimeMillis() - c.fetchedAt > STALE_MS;
    }

    /** ดึงจากเว็บตามสิทธิ์ปัจจุบัน แปลง แล้วเก็บลงเครื่อง ต้องเรียกบนเธรดเบื้องหลัง */
    CityData fetch(String id) throws IOException {
        String as = fetchAs();
        int lang = L.get();
        if (!keyReady) {
            // กุญแจเซ็นคำขอคิดจากใบรับรองของ APK (อ่านแพ็กเกจ + แฮช) ทำตรงนี้บนเธรดเบื้องหลัง ครั้งแรกที่ต้องใช้ ไม่ถ่วงตอนเปิดแอป
            api.appKey = AppKey.derive(app);
            keyReady = true;
        }
        String json = api.city(id, lang);
        CityData c;
        try {
            c = Transform.fromApi(json, System.currentTimeMillis(), lang);
        } catch (RuntimeException e) {
            throw new IOException(L.t("อ่านข้อมูลจากเว็บไม่ได้", "Could not read the data from the website", "无法读取网站数据"));
        }
        if (!id.equals(c.id)) throw new IOException(L.t("ข้อมูลเมืองไม่ตรง", "The map data does not match", "地图数据不匹配"));
        c.fetchedAs = as;
        // ชื่อเมืองใช้ของรายชื่อในแอป (มีครบสามภาษา) ประตูของแอปบนเว็บรุ่นก่อนยังไม่ส่งชื่ออังกฤษกับจีนของเมืองมา
        CityInfo ci = info(id);
        String listed = ci == null ? null : lang == L.EN ? ci.nameEn : lang == L.ZH ? ci.nameZh : ci.nameTh;
        if (listed != null && !listed.isEmpty()) c.name = listed;
        if (c.col.length == 0) {
            // คำตอบไม่มีจุดของสะสม (ประตูของแอปบนเว็บรุ่นก่อน 4 ธ.ค. 2026) ใช้ของชุดเริ่มต้นในแอป โหมดของสะสมจะได้ไม่หายหลังล็อกอิน
            CityData seed = seed(id, lang);
            if (seed != null && seed.col.length > 0) {
                c.col = seed.col;
                c.colName = seed.colName;
                c.colInfo = seed.colInfo;
            }
        }
        File tmp = new File(app.getFilesDir(), "city-" + id + "-" + L.code(lang) + ".tmp");
        DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)));
        try {
            c.write(o);
        } finally {
            o.close();
        }
        File dst = cacheFile(id, lang);
        if (dst.exists()) dst.delete();
        if (!tmp.renameTo(dst)) throw new IOException(L.t("บันทึกลงเครื่องไม่ได้", "Could not save to the device", "无法保存到设备"));
        return c;
    }

    // ───────── ความคืบหน้า ─────────

    private static List<String> split(String s) {
        if (s == null || s.isEmpty()) return new ArrayList<String>();
        return Arrays.asList(s.split(","));
    }

    private static String joinKeys(List<String> keys) {
        StringBuilder b = new StringBuilder(keys.size() * 8);
        for (String k : keys) b.append(b.length() > 0 ? "," : "").append(k);
        return b.toString();
    }

    /** โหมดที่ผู้ใช้เลือกไว้ของเมืองนี้ (เมืองที่ไม่มีจุดของสะสม = จุดปริศนาเสมอ) */
    int mode(CityData c) {
        return c != null && c.col.length > 0 && prefs.getInt("mo:" + c.id, MODE_EXPLORE) == MODE_COLLECT ? MODE_COLLECT : MODE_EXPLORE;
    }

    boolean collectMode() {
        return walker != null && walker.city.collectMode;
    }

    /** สลับโหมดของเมืองที่เปิดอยู่: บันทึกของโหมดเดิม แล้วเปิดตัวเดินเก็บของอีกโหมด (ความคืบหน้าแยกกัน ไม่หาย) */
    void setMode(int m) {
        if (walker == null || data == null || data.col.length == 0 || mode(data) == m) return;
        save(walker);
        prefs.edit().putInt("mo:" + data.id, m).apply();
        openWalker(data);
    }

    Walker openWalker(CityData c) {
        String id = c.id;
        data = c;
        boolean col = mode(c) == MODE_COLLECT;
        String x = col ? COL : "";
        Walker w = new Walker(col ? c.collectView() : c, split(prefs.getString("d:" + id + x, null)), prefs.getString("c:" + id + x, null),
                prefs.getInt("m:" + id, Walker.ALL), prefs.getString("r:" + id + x, null));
        walker = w;
        java.util.HashSet<String> inCity = new java.util.HashSet<String>(w.size() * 2);
        for (int i = 0; i < w.size(); i++) inCity.add(w.at(i).key);
        foreignDone = new ArrayList<String>();
        for (String k : split(prefs.getString("d:" + id + x, null))) if (!inCity.contains(k)) foreignDone.add(k);
        savedFor = null;
        if (!id.equals(prefs.getString("last", null))) prefs.edit().putString("last", id).apply();
        // บอกทุกหน้าจอ: ปุ่มลอยที่เปิดค้างอยู่ต้องเปลี่ยนตามเมืองใหม่ทันที ไม่ใช่รอให้กดอะไรก่อน
        changed();
        return w;
    }

    /** สลับข้อมูลใหม่เข้ามาแทน (หลังดึงจากเว็บ) โดยคงความคืบหน้าและจุดปัจจุบันไว้ */
    Walker swapData(CityData fresh) {
        Walker old = walker;
        if (old == null || !old.city.id.equals(fresh.id)) return openWalker(fresh);
        save(old);
        return openWalker(fresh);
    }

    /** ล้างเครื่องหมายเก็บแล้วของเมืองที่เปิดอยู่ เฉพาะโหมดที่ใช้อยู่ (อีกโหมดไม่ถูกแตะ) */
    void resetProgress() {
        Walker w = walker;
        if (w == null) return;
        prefs.edit().remove("d:" + w.city.id + (w.city.collectMode ? COL : "")).apply();
        foreignDone.clear();
        w.reset();
        changed();
    }

    void save(Walker w) {
        boolean col = w.city.collectMode;
        String id = w.city.id + (col ? COL : "");
        boolean all = w != savedFor;
        SharedPreferences.Editor e = null;
        if (all || savedDoneVer != w.doneVersion()) {
            e = prefs.edit();
            List<String> done = new ArrayList<String>(w.doneKeys());
            if (w == walker) done.addAll(foreignDone);
            e.putString("d:" + id, joinKeys(done));
            e.putString("n:" + id, w.doneAll() + "/" + w.size() + "/" + w.city.fetchedAs);
        }
        String cur = w.curKey(), ref = w.refKey();
        if (all || !same(cur, savedCur)) {
            if (e == null) e = prefs.edit();
            if (cur != null) e.putString("c:" + id, cur);
            else e.remove("c:" + id);
        }
        if (all || !same(ref, savedRef)) {
            if (e == null) e = prefs.edit();
            if (ref != null) e.putString("r:" + id, ref);
            else e.remove("r:" + id);
        }
        if (!col && (all || savedMask != w.mask())) {
            if (e == null) e = prefs.edit();
            e.putInt("m:" + id, w.mask());
        }
        if (e != null) e.apply();
        savedFor = w;
        savedDoneVer = w.doneVersion();
        savedMask = w.mask();
        savedCur = cur;
        savedRef = ref;
    }

    private static boolean same(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }
    /** {เก็บแล้ว, จำนวนจุดที่เห็น} รวมทุกเมือง สำหรับสรุปบนสุดของหน้าเลือกเมือง */
    int[] totals() {
        int done = 0, all = 0;
        for (CityInfo c : cities()) {
            int[] s = summary(c);
            done += s[0];
            all += s[1];
        }
        return new int[] {done, all};
    }

    /**
     * {เก็บแล้ว, จำนวนจุดที่เห็น} สำหรับหน้าเลือกเมือง อ่านจากสรุปที่จดไว้ ไม่ต้องเปิดไฟล์ข้อมูล
     * สรุปที่จดไว้ตอนสิทธิ์อีกระดับใช้ไม่ได้ ให้ประมาณจากจำนวนคีย์ที่เก็บแล้วกับจำนวนจุดตามระดับ จนกว่าจะเปิดเมืองนั้นอีกครั้ง
     */
    int[] summary(CityInfo c) {
        String as = fetchAs();
        String s = prefs.getString("n:" + c.id, null);
        if (s != null) {
            String[] f = s.split("/");
            if (f.length == 3 && f[2].equals(as)) {
                try {
                    int done = Integer.parseInt(f[0]), all = Integer.parseInt(f[1]);
                    // สรุปที่จดไว้ตอนชุดเริ่มต้นของแอปรุ่นก่อน ใช้ไม่ได้แล้วถ้าชุดสาธารณะเปลี่ยนจำนวน (4 ธ.ค. 2026 เว็บเปลี่ยนจาก 30% เป็น 60%
                    // เมืองที่ยังไม่ได้เปิดหลังอัปเดตแอปโชว์ "0 จาก 100" ทั้งที่เปิดให้ 208) ไม่ล็อกอินและไม่มีแคชจากเว็บ = แอปใช้ชุดเริ่มต้นอยู่ จำนวนต้องเท่าชุดเริ่มต้น
                    if ("public".equals(as) && all != c.seedCount && !hasCache(c.id)) return new int[] {Math.min(done, c.seedCount), c.seedCount};
                    return new int[] {done, all};
                } catch (NumberFormatException e) {
                    // ตกไปใช้ค่าประมาณ
                }
            }
        }
        int avail = "guild".equals(as) || "admin".equals(as) ? c.total : c.seedCount;
        int done = split(prefs.getString("d:" + c.id, null)).size();
        return new int[] {Math.min(done, avail), avail};
    }

    /** มีชุดที่ดึงจากเว็บเก็บอยู่ในเครื่องไหม (ภาษาไหนก็ได้) */
    private boolean hasCache(String id) {
        return cacheFile(id, L.TH).isFile() || cacheFile(id, L.EN).isFile() || cacheFile(id, L.ZH).isFile();
    }

    /** {เก็บแล้ว, ทั้งหมด} ของจุดเก็บของสะสมของเมืองนี้ (ของสะสมเปิดให้ทุกคน ไม่ขึ้นกับสิทธิ์) */
    int[] collectSummary(CityInfo c) {
        String s = prefs.getString("n:" + c.id + COL, null);
        if (s != null) {
            String[] f = s.split("/");
            if (f.length >= 2) {
                try {
                    return new int[] {Integer.parseInt(f[0]), Integer.parseInt(f[1])};
                } catch (NumberFormatException e) {
                    // ตกไปใช้ค่าจากรายชื่อเมือง
                }
            }
        }
        return new int[] {Math.min(split(prefs.getString("d:" + c.id + COL, null)).size(), c.colCount), c.colCount};
    }

    String lastCity() {
        return prefs.getString("last", null);
    }

    void forgetLast() {
        prefs.edit().remove("last").apply();
    }
}
