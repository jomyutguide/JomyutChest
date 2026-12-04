package com.jomyutguide.walker.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * แปลงคำตอบของ `/api/city/<เมือง>` เป็นรายการจุดเดินเก็บ
 *
 * 🔒 ตัวนี้ไม่ตัดสินสิทธิ์อะไรเลย เซิร์ฟเวอร์ส่งมากี่จุดก็ใช้เท่านั้น (ทั่วไปช่วงต้นเส้นทาง กิลด์ครบ)
 * วิธีรวมแถวเหมือนหน้าสำรวจของเว็บ: จุดที่มีวิธีทำแต่ไม่อยู่ในชุดพิกัด + จุดจากชุดพิกัด แล้วเรียงตามเส้นทาง
 *
 * 🌏 ภาษา: ข้อความวิธีทำ เว็บแปลมาให้แล้วตามที่ขอ (`?lang=`) ตัวนี้แค่เลือกช่องชื่อให้ตรงภาษา (ลำดับสำรองเดียวกับเว็บ)
 *    กับเขียนป้ายที่แอปเติมเอง (บริเวณ วิธีเล่น พิกัดสำรอง ชิ้นที่) เป็นภาษานั้น ผลลัพธ์เป็นข้อความสำเร็จ เปลี่ยนภาษา = แปลงใหม่จากคำตอบของภาษานั้น
 */
public final class Transform {
    private Transform() {
    }

    private static final class Detail {
        String id;
        byte cat;
        boolean hasCoords;
        int x, y, z;
        boolean hasZ;
        String title;
        String body;
        String imgs;
    }

    /** คำตอบภาษาไทย (ตัวทดสอบเดิมกับเครื่องมือที่ไม่สนภาษาใช้ตัวนี้) */
    public static CityData fromApi(String json, long fetchedAt) {
        return fromApi(json, fetchedAt, L.TH);
    }

    public static CityData fromApi(String json, long fetchedAt, int lang) {
        lang = L.norm(lang);
        Object root = MiniJson.parse(json);
        Object ex = MiniJson.get(root, "exploration");
        Object gp = MiniJson.get(ex, "gamePoints");
        if (MiniJson.obj(root) == null || MiniJson.obj(gp) == null) {
            throw new IllegalArgumentException("ไม่พบชุดพิกัดของเมืองนี้");
        }

        CityData c = new CityData();
        c.id = MiniJson.str(root, "id");
        c.name = clean(name(root, lang), lang);
        c.lang = lang;
        c.tier = MiniJson.bool(MiniJson.get(root, "isGuild")) ? "guild"
                : MiniJson.bool(MiniJson.get(root, "isMember")) ? "member" : "public";
        c.total = (int) MiniJson.num(MiniJson.get(gp, "total"), 0);
        c.hidden = (int) MiniJson.num(MiniJson.get(gp, "hiddenCount"), 0);
        c.fetchedAt = fetchedAt;

        // วิธีเล่นปริศนาแต่ละแบบ หีบอ้างด้วย id (ภาพของแบบนั้นไปอยู่ในภาพประกอบของหีบ)
        Map<String, String> kindText = new HashMap<String, String>();
        Map<String, String> kindImg = new HashMap<String, String>();
        for (Object k : MiniJson.arr(MiniJson.get(ex, "puzzleKinds"))) {
            String id = MiniJson.str(k, "id");
            String how = MiniJson.str(k, "how");
            if (id == null || how == null) continue;
            String nm = clean(name(k, lang), lang);
            kindText.put(id, (nm == null ? "" : nm + L.pick(lang, ": ", ": ", "：")) + how);
            String line = imgLine(MiniJson.get(k, "image"), nm, lang);
            if (line != null) kindImg.put(id, line);
        }

        List<Detail> details = new ArrayList<Detail>();
        Map<String, Detail> detailMap = new HashMap<String, Detail>();
        for (Object p : MiniJson.arr(MiniJson.get(ex, "puzzles"))) {
            Detail d = new Detail();
            d.id = MiniJson.str(p, "id");
            if (d.id == null) continue;
            d.cat = Pt.PUZZLE;
            coords(d, p);
            d.title = clean(name(p, lang), lang);
            d.body = clean(join("\n", MiniJson.str(p, "note"), alt(p, lang)), lang);
            d.imgs = images(MiniJson.get(p, "images"), null, lang);
            details.add(d);
            detailMap.put(d.id, d);
        }
        for (Object ch : MiniJson.arr(MiniJson.get(ex, "chests"))) {
            Detail d = new Detail();
            d.id = MiniJson.str(ch, "id");
            if (d.id == null) continue;
            d.cat = Pt.CHEST;
            coords(d, ch);
            String pw = MiniJson.str(ch, "password");
            d.title = pw != null ? L.pick(lang, "หีบใส่รหัส ", "Password-locked chest ", "密码箱 ") + pw
                    : L.pick(lang, "หีบที่ต้องแก้กลไกก่อน", "Chest requiring puzzle solution", "需先解开机关的宝箱");
            String area = MiniJson.str(ch, "area");
            StringBuilder kinds = new StringBuilder();
            StringBuilder kimg = new StringBuilder();
            for (Object kid : MiniJson.arr(MiniJson.get(ch, "kinds"))) {
                String t = kid instanceof String ? kindText.get(kid) : null;
                if (t != null) kinds.append(kinds.length() > 0 ? "\n" : "").append(L.pick(lang, "วิธีเล่น ", "How to play ", "玩法 ")).append(t);
                String im = kid instanceof String ? kindImg.get(kid) : null;
                if (im != null) kimg.append(kimg.length() > 0 ? "\n" : "").append(im);
            }
            d.body = clean(join("\n", area == null ? null : L.pick(lang, "บริเวณ ", "Area: ", "区域：") + area, MiniJson.str(ch, "how"),
                    alt(ch, lang), kinds.length() > 0 ? kinds.toString() : null), lang);
            d.imgs = images(MiniJson.get(ch, "images"), kimg.length() > 0 ? kimg.toString() : null, lang);
            details.add(d);
            detailMap.put(d.id, d);
        }
        Map<String, String> bossName = new HashMap<String, String>();
        for (Object b : MiniJson.arr(MiniJson.get(ex, "bosses"))) {
            String id = MiniJson.str(b, "id");
            String nm = clean(name(b, lang), lang);
            if (id != null && nm != null) bossName.put(id, nm);
        }

        List<Object> points = MiniJson.arr(MiniJson.get(gp, "points"));
        Set<String> twin = new HashSet<String>();
        for (Object p : points) {
            String has = MiniJson.str(p, "has");
            if (has != null) twin.add(has);
        }

        List<Pt> rows = new ArrayList<Pt>();
        // จุดที่มีวิธีทำ แต่ชุดพิกัดจับคู่ไม่ได้
        for (Detail d : details) {
            if (twin.contains(d.id) || !d.hasCoords) continue;
            Pt r = new Pt();
            r.key = d.id;
            r.cat = d.cat;
            r.x = d.x;
            r.y = d.y;
            r.z = d.z;
            r.hasZ = d.hasZ;
            r.title = d.title;
            r.body = d.body;
            r.imgs = d.imgs;
            r.more = r.body != null || r.imgs != null;
            rows.add(r);
        }
        for (Object p : points) {
            List<Object> co = MiniJson.arr(MiniJson.get(p, "coords"));
            Object sn = MiniJson.get(p, "sn");
            if (co.size() < 2 || !MiniJson.isNum(sn)) continue;
            Pt r = new Pt();
            r.key = "gp-" + (long) MiniJson.num(sn, 0);
            String cat = MiniJson.str(p, "cat");
            r.cat = "chest".equals(cat) ? Pt.CHEST : "monster".equals(cat) ? Pt.MONSTER : Pt.PUZZLE;
            r.x = (int) Math.round(MiniJson.num(co.get(0), 0));
            r.y = (int) Math.round(MiniJson.num(co.get(1), 0));
            Object z = MiniJson.get(p, "z");
            if (MiniJson.isNum(z)) { r.z = (int) Math.round(MiniJson.num(z, 0)); r.hasZ = true; }
            r.where = MiniJson.str(p, "where"); // เก็บดิบไว้ก่อน ใช้แยกฉากตอนเรียงเส้นทางให้ตรงกับเว็บ
            String has = MiniJson.str(p, "has");
            Detail d = has == null ? null : detailMap.get(has);
            if (d != null) {
                r.title = d.title;
                r.body = d.body;
                r.imgs = d.imgs;
            } else if (has != null && bossName.containsKey(has)) {
                r.title = bossName.get(has);
            }
            Object ev = MiniJson.get(p, "event");
            if (MiniJson.obj(ev) != null) {
                String nm = clean(name(ev, lang), lang);
                String body = eventBody(ev, lang);
                if (nm != null) r.title = r.title == null ? nm : r.title + " / " + nm;
                if (body != null) r.body = r.body == null ? body : r.body + "\n" + body;
            }
            r.more = r.body != null || r.imgs != null;
            rows.add(r);
        }

        Pt[] list = rows.toArray(new Pt[0]);
        // ลำดับเดิน: ใช้ของเซิร์ฟเวอร์ (คิดทั้งแมพให้เดินสั้นที่สุด แล้วตัดตามสิทธิ์) ไม่มีหรือไม่ครบ = เรียงเองแบบเดิม
        int[] order = serverOrder(MiniJson.arr(MiniJson.get(gp, "order")), list);
        if (order == null) order = RouteSort.order(list);
        c.pts = new Pt[list.length];
        for (int i = 0; i < order.length; i++) {
            Pt p = list[order[i]];
            p.where = clean(p.where, lang); // เรียงเสร็จแล้วค่อยตัดชื่อจีนในวงเล็บออกสำหรับแสดงผล
            c.pts[i] = p;
        }
        collect(c, MiniJson.get(ex, "collect"), lang);
        return c;
    }

    /**
     * ลำดับเดินจากเซิร์ฟเวอร์ (`gamePoints.order` = key ของทุกแถวตามลำดับ) คืนเลขแถวของ list ตามลำดับนั้น
     * คืน null ถ้าไม่มี หรือไม่ตรงกับแถวที่มีจริงแม้ตัวเดียว (เว็บรุ่นเก่า หรือข้อมูลผิดรูป) ให้ผู้เรียกเรียงเอง
     */
    static int[] serverOrder(List<Object> keys, Pt[] list) {
        if (keys.isEmpty() || keys.size() != list.length) return null;
        Map<String, Integer> at = new HashMap<String, Integer>(list.length * 2);
        for (int i = 0; i < list.length; i++) at.put(list[i].key, i);
        int[] out = new int[list.length];
        boolean[] seen = new boolean[list.length];
        for (int i = 0; i < out.length; i++) {
            Object k = keys.get(i);
            Integer j = k instanceof String ? at.get(k) : null;
            if (j == null || seen[j]) return null;
            seen[j] = true;
            out[i] = j;
        }
        return out;
    }

    /**
     * จุดเก็บของสะสมประจำแมพ (โหมดที่สองของแอป) เปิดให้ทุกคนเหมือนบนเว็บ
     * ลำดับเดิน: ช่อง `walk` ของเซิร์ฟเวอร์ (เลข no ตามลำดับ) ไม่มีหรือไม่ครบ = เรียงเอง
     * ชื่อย่านของจุดไปอยู่ในวิธีทำ ไม่ใส่ `where` เพราะช่องนั้นหมายถึงฉากย่อย (ถ้ำ ใต้น้ำ) ที่ต้องเข้าออก
     */
    private static void collect(CityData c, Object col, int lang) {
        List<Pt> rows = new ArrayList<Pt>();
        Map<Long, Integer> byNo = new HashMap<Long, Integer>();
        for (Object p : MiniJson.arr(MiniJson.get(col, "points"))) {
            List<Object> co = MiniJson.arr(MiniJson.get(p, "coords"));
            Object no = MiniJson.get(p, "no");
            if (co.size() < 2 || !MiniJson.isNum(co.get(0)) || !MiniJson.isNum(co.get(1)) || !MiniJson.isNum(no)) continue;
            long n = (long) MiniJson.num(no, 0);
            if (byNo.containsKey(n)) continue;
            Pt r = new Pt();
            r.key = "col-" + n;
            r.cat = Pt.COLLECT;
            r.x = (int) Math.round(MiniJson.num(co.get(0), 0));
            r.y = (int) Math.round(MiniJson.num(co.get(1), 0));
            Object z = MiniJson.get(p, "z");
            if (MiniJson.isNum(z)) { r.z = (int) Math.round(MiniJson.num(z, 0)); r.hasZ = true; }
            r.title = L.pick(lang, "ชิ้นที่ " + n, "Piece " + n, "第 " + n + " 件");
            String note = MiniJson.str(p, "note");
            r.body = clean(join("\n", MiniJson.str(p, "where"), note), lang);
            r.more = note != null; // ย่านของชิ้นมีทุกชิ้น ไม่นับเป็นรายละเอียดเพิ่ม (ดู Pt.more)
            byNo.put(n, rows.size());
            rows.add(r);
        }
        if (rows.isEmpty()) return;
        Pt[] list = rows.toArray(new Pt[0]);
        int[] order = null;
        List<Object> walk = MiniJson.arr(MiniJson.get(col, "walk"));
        if (walk.size() == list.length) {
            order = new int[list.length];
            boolean[] seen = new boolean[list.length];
            for (int i = 0; i < order.length; i++) {
                Object w = walk.get(i);
                Integer j = MiniJson.isNum(w) ? byNo.get((long) MiniJson.num(w, 0)) : null;
                if (j == null || seen[j]) { order = null; break; }
                seen[j] = true;
                order[i] = j;
            }
        }
        if (order == null) order = RouteSort.order(list);
        c.col = new Pt[list.length];
        for (int i = 0; i < order.length; i++) c.col[i] = list[order[i]];
        c.colName = clean(name(col, lang), lang);
        c.colInfo = clean(join("\n", MiniJson.str(col, "exchange"), MiniJson.str(col, "tip")), lang);
    }

    /**
     * ชื่อตามภาษา ลำดับสำรองเดียวกับเว็บ: ภาษาที่เลือกก่อน แล้วไล่ไปตัวที่มีแน่ ๆ
     * ไทย: ชื่อเซิร์ฟไทย > คำแปลของเรา · อังกฤษ: ชื่อทางการ > ชื่อที่เราตั้ง > จีน · จีน: ชื่อจีน
     */
    static String name(Object o, int lang) {
        String ths = MiniJson.str(o, "nameThServer"), th = MiniJson.str(o, "nameTh");
        String en = MiniJson.str(o, "nameEn"), eno = MiniJson.str(o, "nameEnOurs"), zh = MiniJson.str(o, "nameZh");
        if (lang == L.EN) return first(en, eno, zh, ths, th);
        if (lang == L.ZH) return first(zh, en, eno, ths, th);
        return first(ths, th, en, eno, zh);
    }

    private static void coords(Detail d, Object o) {
        List<Object> co = MiniJson.arr(MiniJson.get(o, "coords"));
        if (co.size() >= 2 && MiniJson.isNum(co.get(0)) && MiniJson.isNum(co.get(1))) {
            d.hasCoords = true;
            d.x = (int) Math.round(MiniJson.num(co.get(0), 0));
            d.y = (int) Math.round(MiniJson.num(co.get(1), 0));
        }
        Object z = MiniJson.get(o, "z");
        if (MiniJson.isNum(z)) { d.z = (int) Math.round(MiniJson.num(z, 0)); d.hasZ = true; }
    }

    /** พิกัดสำรองของจุดที่ทำมือ */
    private static String alt(Object o, int lang) {
        List<Object> co = MiniJson.arr(MiniJson.get(o, "coordsAlt"));
        if (co.size() < 2 || !MiniJson.isNum(co.get(0)) || !MiniJson.isNum(co.get(1))) return null;
        StringBuilder b = new StringBuilder(L.pick(lang, "พิกัดสำรอง ", "Alternate coordinates ", "备用坐标 "))
                .append((int) Math.round(MiniJson.num(co.get(0), 0))).append(", ")
                .append((int) Math.round(MiniJson.num(co.get(1), 0)));
        Object z = MiniJson.get(o, "coordsAltZ");
        if (MiniJson.isNum(z)) b.append(L.pick(lang, " สูง ", " height ", " 高度 ")).append((int) Math.round(MiniJson.num(z, 0)));
        String note = MiniJson.str(o, "coordsAltNote");
        if (note != null) b.append(" (").append(note).append(")");
        return b.toString();
    }

    /**
     * ภาพประกอบของจุด (ช่อง `images` ของเว็บ) ต่อด้วยภาพของวิธีเล่นปริศนา (extra) คืนบรรทัดละภาพ หรือ null
     * รับเฉพาะที่อยู่ที่ขึ้นต้น /images/ บนเว็บเดียวกัน ที่อยู่อื่นถูกทิ้ง (แอปจะไม่โหลดจากที่อื่น)
     */
    private static String images(Object list, String extra, int lang) {
        StringBuilder b = new StringBuilder();
        for (Object im : MiniJson.arr(list)) {
            String line = imgLine(im, clean(MiniJson.str(im, "caption"), lang), lang);
            if (line != null) b.append(b.length() > 0 ? "\n" : "").append(line);
        }
        if (extra != null) b.append(b.length() > 0 ? "\n" : "").append(extra);
        return b.length() > 0 ? b.toString() : null;
    }

    private static String imgLine(Object im, String caption, int lang) {
        String src = MiniJson.str(im, "src");
        if (src == null || !src.startsWith("/images/") || src.contains("..") || src.indexOf('\t') >= 0 || src.indexOf('\n') >= 0
                || src.indexOf(' ') >= 0 || src.indexOf('?') >= 0 || src.indexOf('#') >= 0) {
            return null;
        }
        int w = (int) MiniJson.num(MiniJson.get(im, "w"), 0), h = (int) MiniJson.num(MiniJson.get(im, "h"), 0);
        String cap = caption == null ? "" : caption.replace('\t', ' ').replace('\n', ' ').trim();
        return src + "\t" + Math.max(0, w) + "\t" + Math.max(0, h) + "\t" + cap;
    }

    private static String eventBody(Object ev, int lang) {
        List<String> lines = new ArrayList<String>();
        String kind = text(MiniJson.get(ev, "kind"), ", ");
        // ชนิดของเหตุการณ์เป็นข้อความไทยที่เว็บไม่ได้แปล หน้าที่ไม่ใช่ไทยไม่โชว์ (กติกาเดียวกับ showKind ของหน้าสำรวจ)
        if (kind != null && (lang == L.TH || !THAI.matcher(kind).find())) lines.add(L.pick(lang, "ชนิด: ", "Type: ", "类型：") + kind);
        String cond = text(MiniJson.get(ev, "condition"), ", ");
        if (cond != null) lines.add(L.pick(lang, "เงื่อนไข: ", "Condition: ", "条件：") + cond);
        Object steps = MiniJson.get(ev, "steps");
        if (steps instanceof List) {
            List<Object> st = MiniJson.arr(steps);
            for (int i = 0; i < st.size(); i++) {
                String s = text(st.get(i), ", ");
                if (s != null) lines.add(st.size() > 1 ? (i + 1) + ". " + s : s);
            }
        } else {
            String s = text(steps, ", ");
            if (s != null) lines.add(s);
        }
        String note = text(MiniJson.get(ev, "note"), "\n");
        if (note != null) lines.add(note);
        String reward = text(MiniJson.get(ev, "reward"), ", ");
        if (reward != null) lines.add(L.pick(lang, "ของที่ได้: ", "Rewards: ", "获得物品：") + reward);
        if (lines.isEmpty()) return null;
        StringBuilder b = new StringBuilder();
        for (String l : lines) b.append(b.length() > 0 ? "\n" : "").append(l);
        return clean(b.toString(), lang);
    }

    /** ค่าที่อาจเป็นสตริงหรือรายการสตริง */
    private static String text(Object o, String sep) {
        if (o instanceof String) return MiniJson.str(o);
        if (o instanceof List) {
            StringBuilder b = new StringBuilder();
            for (Object x : MiniJson.arr(o)) {
                String s = x instanceof String ? MiniJson.str(x) : null;
                if (s != null) b.append(b.length() > 0 ? sep : "").append(s);
            }
            return b.length() > 0 ? b.toString() : null;
        }
        return null;
    }

    private static String first(String... list) {
        for (String s : list) if (s != null && !s.isEmpty()) return s;
        return null;
    }

    private static String join(String sep, String... parts) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.isEmpty()) continue;
            b.append(b.length() > 0 ? sep : "").append(p);
        }
        return b.length() > 0 ? b.toString() : null;
    }

    // วงเล็บที่ข้างในเป็นจีนล้วน (กติกาเดียวกับเว็บ: หน้าไทยกับหน้าอังกฤษโชว์ภาษาเดียว)
    private static final Pattern PAREN = Pattern.compile("\\s*[(（]\\s*((?:[^()（）]|（[^（）]*）)*?)\\s*[)）]");
    private static final Pattern CJK = Pattern.compile("[\\u3400-\\u9FFF]");
    private static final Pattern THAI = Pattern.compile("[\\u0E00-\\u0E7F]");

    /** ตัดชื่อจีนในวงเล็บ กับเครื่องหมายจัดรูปแบบของเว็บ ออกจากข้อความ (ภาษาไทย) */
    public static String clean(String s) {
        return clean(s, L.TH);
    }

    /** ภาษาจีน: วงเล็บที่มีตัวจีนเป็นเนื้อหาปกติ ห้ามตัด ตัดแค่เครื่องหมายจัดรูปแบบ */
    public static String clean(String s, int lang) {
        if (s == null) return null;
        String t = s;
        if (lang != L.ZH && (t.indexOf('(') >= 0 || t.indexOf('（') >= 0)) {
            Matcher m = PAREN.matcher(t);
            StringBuffer b = new StringBuffer();
            while (m.find()) {
                String inner = m.group(1);
                boolean drop = CJK.matcher(inner).find() && !THAI.matcher(inner).find();
                m.appendReplacement(b, drop ? "" : Matcher.quoteReplacement(m.group()));
            }
            m.appendTail(b);
            t = b.toString();
        }
        t = t.replace("**", "").replace("`", "");
        t = t.replaceAll("\\n{3,}", "\n\n").trim();
        return t.isEmpty() ? null : t;
    }
}
