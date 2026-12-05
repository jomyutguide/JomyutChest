package com.jomyutguide.walker.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * กติกาซิงก์เครื่องหมายเก็บแล้วกับบัญชีบนเว็บ ฝั่งแอป (รุ่น 1.7.0 เจ้าของสั่ง 4 ธ.ค. 2026)
 *
 * ตรรกะล้วน ไม่แตะ Android ไม่แตะเครือข่าย ทดสอบได้บนคอม (CoreTest)
 * กติกาเดียวกับหน้าเว็บ แก้ที่นี่ต้องแก้ตัวคู่ของฝั่งเว็บด้วย
 *   1. ติ๊ก = เขียนลงเครื่องทันทีเหมือนเดิม แล้วจดลงคิวไว้ส่งทีหลัง การส่งไม่อยู่ในเส้นทางของการกด
 *   2. ซิงก์ครั้งแรกของบัญชีบนเครื่องนั้น = รวม: ของในเครื่องทุกคีย์ถูกส่งขึ้น ของบนเว็บถูกเติมลงเครื่อง ไม่มีการลบ
 *   3. การเอาติ๊กออกถูกส่งเป็นรายการ off เครื่องอื่นลบตามเฉพาะคีย์ที่เว็บบอกว่า off
 *   4. คีย์ที่ผู้ใช้เพิ่งเปลี่ยนระหว่างรอคำตอบ ชนะคำตอบของเว็บเสมอ
 *
 * คีย์บนเว็บ = รหัสเมือง ขีด คีย์ของแอป (จุดสำรวจ gp-เลข กับรหัสของจุดที่มีวิธีทำ) ส่วนของสะสม col-เลข ของแอป = collect-เลข ของเว็บ
 * ติ๊กในแอปจึงขึ้นบนหน้าสำรวจของเว็บ และกลับกัน
 */
public final class TickSync {
    /** ส่งครั้งละไม่เกินเท่านี้ (เว็บรับ 1,500 ต่อคำขอ) */
    public static final int CHUNK = 1000;

    private TickSync() {
    }

    /** รูปคีย์ที่เว็บรับ: a-z 0-9 กับขีด ขึ้นต้นด้วยตัวอักษรหรือตัวเลข ยาวไม่เกิน 64 */
    public static boolean valid(String k) {
        if (k == null || k.isEmpty() || k.length() > 64) return false;
        for (int i = 0; i < k.length(); i++) {
            char c = k.charAt(i);
            boolean alnum = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
            if (!alnum && !(c == '-' && i > 0)) return false;
        }
        return true;
    }

    /** คีย์ของแอป เป็นคีย์ของเว็บ (null = คีย์นี้ซิงก์ไม่ได้ เช่นช่องล็อก ยังอยู่ในเครื่องตามเดิม) */
    public static String toServer(String cityId, boolean collect, String key) {
        if (cityId == null || key == null || key.isEmpty()) return null;
        String k;
        if (collect) {
            if (!key.startsWith("col-")) return null;
            k = cityId + "-collect-" + key.substring(4);
        } else {
            k = cityId + "-" + key;
        }
        return valid(k) ? k : null;
    }

    public static final class Local {
        public final String city;
        public final boolean collect;
        public final String key;

        Local(String city, boolean collect, String key) {
            this.city = city;
            this.collect = collect;
            this.key = key;
        }
    }

    /** คีย์ของเว็บ กลับเป็นของแอป (null = ไม่ใช่ของเมืองที่แอปรู้จัก เช่นเครื่องหมายของเควส แอปไม่ใช้และไม่แตะ) */
    public static Local fromServer(String k, Collection<String> cityIds) {
        if (k == null) return null;
        String best = null;
        for (String id : cityIds) {
            if (k.length() > id.length() + 1 && k.charAt(id.length()) == '-' && k.startsWith(id) && (best == null || id.length() > best.length())) best = id;
        }
        if (best == null) return null;
        String rest = k.substring(best.length() + 1);
        if (rest.startsWith("collect-")) return new Local(best, true, "col-" + rest.substring(8));
        return new Local(best, false, rest);
    }

    // ───────── คิวรอส่ง ─────────

    /** คิวเป็นข้อความ: บรรทัดละคีย์ ขึ้นต้นด้วย + (ติ๊ก) หรือ - (เอาออก) */
    public static String join(Map<String, Boolean> pend) {
        StringBuilder b = new StringBuilder(pend.size() * 24);
        for (Map.Entry<String, Boolean> e : pend.entrySet()) {
            if (b.length() > 0) b.append('\n');
            b.append(e.getValue() ? '+' : '-').append(e.getKey());
        }
        return b.toString();
    }

    public static LinkedHashMap<String, Boolean> split(String s) {
        LinkedHashMap<String, Boolean> out = new LinkedHashMap<String, Boolean>();
        if (s == null || s.isEmpty()) return out;
        for (String line : s.split("\n")) {
            if (line.length() < 2) continue;
            char c = line.charAt(0);
            String k = line.substring(1);
            if ((c == '+' || c == '-') && valid(k)) out.put(k, c == '+');
        }
        return out;
    }

    /**
     * เตรียมการซิงก์ครั้งแรกของบัญชีนี้บนเครื่องนี้ (หรือเปิดซิงก์ใหม่ หรือเว็บถูกล้าง)
     * ทุกคีย์ที่ติ๊กอยู่ในเครื่องเข้าคิวส่งขึ้น ⇒ เครื่องหมายที่มีอยู่ก่อนมีระบบนี้ไม่หาย
     * คิวเอาออกของบัญชีเดิมยังอยู่ (ผู้ใช้ตั้งใจเอาออกตอนต่อเน็ตไม่ได้) ของบัญชีอื่นทิ้ง
     */
    public static void planFirst(Map<String, Boolean> pend, boolean sameUser, Collection<String> localDone) {
        HashSet<String> local = new HashSet<String>(localDone);
        LinkedHashMap<String, Boolean> next = new LinkedHashMap<String, Boolean>();
        if (sameUser) {
            for (Map.Entry<String, Boolean> e : pend.entrySet()) if (!e.getValue() && !local.contains(e.getKey())) next.put(e.getKey(), false);
        }
        for (String k : localDone) if (valid(k)) next.put(k, true);
        pend.clear();
        pend.putAll(next);
    }

    public static final class Batch {
        public final List<String> on = new ArrayList<String>();
        public final List<String> off = new ArrayList<String>();

        public int size() {
            return on.size() + off.size();
        }
    }

    /** หยิบคิวชุดแรกไปส่ง (ไม่ลบออกจากคิวจนกว่าเว็บจะตอบ) */
    public static Batch take(Map<String, Boolean> pend, int max) {
        Batch b = new Batch();
        int n = 0;
        for (Map.Entry<String, Boolean> e : pend.entrySet()) {
            if (n++ >= max) break;
            (e.getValue() ? b.on : b.off).add(e.getKey());
        }
        return b;
    }

    public static String body(long since, Batch b) {
        StringBuilder s = new StringBuilder(64 + b.size() * 28);
        s.append("{\"since\":").append(since).append(",\"on\":");
        list(s, b.on);
        s.append(",\"off\":");
        list(s, b.off);
        return s.append('}').toString();
    }

    private static void list(StringBuilder s, List<String> keys) {
        s.append('[');
        for (int i = 0; i < keys.size(); i++) {
            if (i > 0) s.append(',');
            s.append(MiniJson.quote(keys.get(i)));
        }
        s.append(']');
    }

    public static final class Delta {
        public long rev;
        public boolean full;
        public final List<String> on = new ArrayList<String>();
        public final List<String> off = new ArrayList<String>();
    }

    /** อ่านคำตอบของเว็บ (null = รูปผิด ถือว่าซิงก์รอบนี้ไม่สำเร็จ ไม่แตะของในเครื่อง) */
    public static Delta parse(String json) {
        Object j;
        try {
            j = json == null || json.isEmpty() ? null : MiniJson.parse(json);
        } catch (RuntimeException e) {
            return null;
        }
        Object rev = MiniJson.get(j, "rev");
        if (!MiniJson.isNum(rev)) return null;
        Delta d = new Delta();
        d.rev = (long) MiniJson.num(rev, 0);
        d.full = MiniJson.bool(MiniJson.get(j, "full"));
        for (Object o : MiniJson.arr(MiniJson.get(j, "on"))) {
            String k = MiniJson.str(o);
            if (valid(k)) d.on.add(k);
        }
        for (Object o : MiniJson.arr(MiniJson.get(j, "off"))) {
            String k = MiniJson.str(o);
            if (valid(k)) d.off.add(k);
        }
        return d;
    }

    /** เว็บตอบแล้ว: ลบออกจากคิวเฉพาะคีย์ที่ค่ายังเท่ากับที่ส่ง (ผู้ใช้กดซ้ำระหว่างรอ = ยังอยู่ในคิว) */
    public static void ack(Map<String, Boolean> pend, Batch sent) {
        for (String k : sent.on) if (Boolean.TRUE.equals(pend.get(k))) pend.remove(k);
        for (String k : sent.off) if (Boolean.FALSE.equals(pend.get(k))) pend.remove(k);
    }

    /** ตัดคำตอบส่วนที่สวนทางกับสิ่งที่ผู้ใช้เพิ่งกดและยังรอส่งอยู่ (ของผู้ใช้ชนะ) */
    public static void filter(Delta d, Map<String, Boolean> pend) {
        for (Iterator<String> it = d.on.iterator(); it.hasNext();) if (Boolean.FALSE.equals(pend.get(it.next()))) it.remove();
        for (Iterator<String> it = d.off.iterator(); it.hasNext();) if (Boolean.TRUE.equals(pend.get(it.next()))) it.remove();
    }
}
