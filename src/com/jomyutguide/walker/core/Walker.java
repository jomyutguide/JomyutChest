package com.jomyutguide.walker.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * สถานะการเดินเก็บของเมืองหนึ่ง ไม่พึ่ง Android ทดสอบบน JVM ได้
 *
 * แบบที่เจ้าของสั่ง 4 ธ.ค. 2026: "ตอนกดย้อน บางครั้งแค่อยากย้อนดูพิกัดเฉย ๆ ไม่ต้องเอาเก็บแล้วออก
 * ปรับเป็นใช้ลูกศรซ้ายขวา แล้วมีปุ่มแค่บอกว่าเก็บแล้ว ถ้ากดซ้ำเป็นยังไม่เก็บ"
 *
 *   จุดที่ดูอยู่  = เลื่อนไปมาได้อิสระด้วยลูกศร ทั้งจุดที่เก็บแล้วและยังไม่เก็บ (step)
 *   เก็บแล้ว      = ธงของแต่ละจุด สลับได้ ไม่เกี่ยวกับการเลื่อน (toggleCurrent / toggleDone)
 *   ไปต่อ         = จุดที่ยังไม่เก็บถัดไปตามเส้นทาง ปุ่มลอยใช้หลังติ๊ก (nextTodo)
 */
public final class Walker {
    public static final int ALL = 7;
    /** คีย์ที่ใช้จำว่าค้างอยู่ที่ช่องล็อก (ไม่ซ้ำกับคีย์ของจุดจริง) */
    public static final String LOCK_KEY = "@lock";

    /** ตำแหน่งที่คิดว่าผู้เล่นยืนอยู่ (จุดที่เพิ่งติ๊กเก็บ หรือพิกัดที่พิมพ์เอง) */
    public static final class Ref {
        public int x, y, z;
        public boolean hasZ;
        public String where;
    }

    /** คำแนะนำจากตำแหน่งล่าสุดไปยังจุดที่ดูอยู่ */
    public static final class Guide {
        public boolean hasRef;
        public int dx, dy, dz;
        public boolean hasDz;
        public int dist;
        /** ต้องเข้าฉากย่อยนี้ก่อน (null = ไม่ต้อง) */
        public String enter;
        /** ต้องออกจากฉากย่อยนี้ก่อน (null = ไม่ต้อง) */
        public String leave;
    }

    public final CityData city;
    private final Pt[] pts;
    private final boolean[] done;
    private int mask = ALL;
    /** ดัชนีของจุดที่ดูอยู่ หรือ -1 ถ้าไม่มีจุดตามตัวกรองเลย */
    private int cur = -1;
    /**
     * กำลังดู "ช่องล็อก" ท้ายเส้นทาง: บัญชีนี้ยังมีจุดที่ไม่เห็น (city.hidden มากกว่า 0) กดถัดไปจากจุดสุดท้ายจะมาตกที่นี่
     * เจ้าของสั่ง 4 ธ.ค. 2026: "ถ้า account นั้นไม่ใช่สมาชิกกิล แล้วกดกล่องถัดไป ต้องแสดงว่าข้อมูลกล่องถูกล็อก"
     * ระหว่างนี้ cur ชี้จุดสุดท้ายตามตัวกรอง แต่ current() คืน null
     */
    private boolean atLock;
    /** เพิ่มทุกครั้งที่เครื่องหมายเก็บแล้วของจุดใดเปลี่ยน ผู้บันทึกใช้ดูว่าต้องเขียนรายการเก็บแล้วใหม่ไหม */
    private int doneVer;
    private Ref ref;
    /** คีย์ของจุดที่ใช้เป็นตำแหน่งล่าสุด (null = ไม่มี หรือมาจากพิกัดที่พิมพ์เอง) ใช้จำข้ามการปิดแอป */
    private String refKey;

    public Walker(CityData city, Collection<String> doneKeys, String curKey, int mask, String refKey) {
        this.city = city;
        this.pts = city.pts;
        this.done = new boolean[pts.length];
        this.mask = (mask & ALL) == 0 ? ALL : (mask & ALL);
        Map<String, Integer> idx = new HashMap<String, Integer>(pts.length * 2);
        for (int i = 0; i < pts.length; i++) idx.put(pts[i].key, i);
        if (doneKeys != null) for (String k : doneKeys) { Integer i = idx.get(k); if (i != null) done[i] = true; }
        Integer ri = refKey == null ? null : idx.get(refKey);
        if (ri != null) {
            this.ref = refOf(pts[ri]);
            this.refKey = refKey;
        }
        Integer c = curKey == null ? null : idx.get(curKey);
        if (LOCK_KEY.equals(curKey) && hasLock() && lastMatch() >= 0) {
            cur = lastMatch();
            atLock = true;
        } else if (c != null && match(c)) {
            cur = c;
            // เปิดแอปกลับมาแล้วจุดที่ค้างไว้เก็บไปแล้ว = เดินต่อที่จุดยังไม่เก็บถัดไป (ไม่มีแล้วก็อยู่ที่เดิม)
            if (done[c]) nextTodo();
        } else {
            home();
        }
    }

    private boolean match(int i) {
        // จุดเก็บของสะสมไม่มีตัวกรองชนิด (โหมดของสะสมมีชนิดเดียว)
        return pts[i].cat == Pt.COLLECT || (mask & (1 << pts[i].cat)) != 0;
    }

    private int firstMatch() {
        for (int i = 0; i < pts.length; i++) if (match(i)) return i;
        return -1;
    }

    private int lastMatch() {
        for (int i = pts.length - 1; i >= 0; i--) if (match(i)) return i;
        return -1;
    }

    /** จุดที่ยังไม่เก็บตัวแรก เริ่มดูที่ from วนรอบได้ หรือ -1 */
    private int findTodo(int from) {
        int n = pts.length;
        if (n == 0) return -1;
        int f = ((from % n) + n) % n;
        for (int s = 0; s < n; s++) {
            int j = (f + s) % n;
            if (!done[j] && match(j)) return j;
        }
        return -1;
    }

    /** ตั้งจุดที่ดูอยู่ใหม่: จุดยังไม่เก็บตัวแรกตามเส้นทาง ไม่มีแล้วก็จุดแรกตามตัวกรอง */
    private void home() {
        cur = findTodo(0);
        if (cur >= 0) return;
        for (int i = 0; i < pts.length; i++) {
            if (match(i)) { cur = i; return; }
        }
    }

    private static Ref refOf(Pt p) {
        Ref r = new Ref();
        r.x = p.x;
        r.y = p.y;
        r.z = p.z;
        r.hasZ = p.hasZ;
        r.where = p.where;
        return r;
    }

    // ───────── การกระทำ ─────────

    /** ลูกศร: เลื่อนไปจุดก่อนหน้า (-1) หรือถัดไป (+1) ตามลำดับเส้นทาง ไม่แตะเครื่องหมายเก็บแล้ว วนรอบได้ */
    public boolean step(int dir) {
        int n = pts.length;
        if (n == 0 || dir == 0) return false;
        int d = dir > 0 ? 1 : -1;
        if (atLock) {
            // ออกจากช่องล็อก: ขวา = วนไปจุดแรก · ซ้าย = กลับจุดสุดท้าย
            int j = d > 0 ? firstMatch() : lastMatch();
            if (j < 0) return false;
            atLock = false;
            cur = j;
            return true;
        }
        if (hasLock() && cur >= 0 && cur == (d > 0 ? lastMatch() : firstMatch())) {
            // สุดทางที่บัญชีนี้เห็น (หรือย้อนจากจุดแรก) = ช่องล็อก
            cur = lastMatch();
            atLock = true;
            return true;
        }
        int from = cur < 0 ? (d > 0 ? -1 : 0) : cur;
        for (int s = 1; s <= n; s++) {
            int j = (((from + d * s) % n) + n) % n;
            if (!match(j)) continue;
            if (j == cur) return false;
            cur = j;
            return true;
        }
        return false;
    }

    /** ติ๊กจุดที่ดูอยู่ว่าเก็บแล้ว (ถ้ายังไม่ได้ติ๊ก) และจำว่าผู้เล่นอยู่ตรงนี้ จุดที่ดูอยู่ไม่ขยับ */
    public boolean collect() {
        if (atLock || cur < 0 || done[cur]) return false;
        done[cur] = true;
        doneVer++;
        ref = refOf(pts[cur]);
        refKey = pts[cur].key;
        return true;
    }

    /** ปุ่ม "เก็บแล้ว": ยังไม่ติ๊ก = ติ๊ก · ติ๊กแล้วกดซ้ำ = เอาออก คืนสถานะใหม่ (true = เก็บแล้ว) จุดที่ดูอยู่ไม่ขยับ */
    public boolean toggleCurrent() {
        if (atLock || cur < 0) return false;
        if (done[cur]) {
            done[cur] = false;
            doneVer++;
            return false;
        }
        return collect();
    }

    /** ไปจุดที่ยังไม่เก็บถัดไปตามเส้นทาง คืน false ถ้าไม่เหลือแล้ว (จุดที่ดูอยู่ไม่ขยับ) */
    public boolean nextTodo() {
        if (atLock) return false;
        if (hasLock()) {
            // มีจุดที่ล็อกต่อท้าย: มองไปข้างหน้าอย่างเดียว สุดทางที่เห็นแล้ว = ไปช่องล็อก ไม่วนกลับไปต้นทาง
            for (int k = cur + 1; k < pts.length; k++) {
                if (!done[k] && match(k)) { cur = k; return true; }
            }
            if (cur < 0) return false;
            cur = lastMatch();
            atLock = true;
            return true;
        }
        int j = findTodo(cur < 0 ? 0 : cur + 1);
        if (j < 0 || j == cur) return false;
        cur = j;
        return true;
    }

    /** ผู้เล่นบอกพิกัดที่ยืนอยู่ ย้ายไปจุดที่ยังไม่เก็บซึ่งใกล้ที่สุด */
    public boolean jumpNear(int x, int y) {
        int best = -1;
        long bd = Long.MAX_VALUE;
        for (int i = 0; i < pts.length; i++) {
            if (done[i] || !match(i)) continue;
            long dx = pts[i].x - x, dy = pts[i].y - y;
            long d = dx * dx + dy * dy;
            if (d < bd) { bd = d; best = i; }
        }
        if (best < 0) return false;
        Ref r = new Ref();
        r.x = x;
        r.y = y;
        r.where = pts[best].where; // ไม่รู้ว่าผู้เล่นอยู่ฉากไหน ถือว่าอยู่ฉากเดียวกับจุดเป้าหมาย
        ref = r;
        refKey = null;
        atLock = false;
        cur = best;
        return true;
    }

    /**
     * ติ๊กหรือเอาติ๊กออกของจุดใดก็ได้ (หน้ารายการจุด) คืนสถานะใหม่: true = เก็บแล้ว
     * ไม่ขยับจุดที่ดูอยู่ และไม่ขยับตำแหน่งล่าสุดของผู้เล่น เพราะเป็นการแก้เครื่องหมาย ไม่ได้เดินไปเก็บจริงตอนนี้
     */
    public boolean toggleDone(int i) {
        if (i < 0 || i >= pts.length) return false;
        done[i] = !done[i];
        doneVer++;
        return done[i];
    }

    /**
     * ตั้งเครื่องหมายเก็บแล้วของจุดนี้ตรง ๆ (ใช้ตอนรับของที่ติ๊กไว้จากเครื่องอื่นหรือหน้าเว็บ) คืน true ถ้าค่าเปลี่ยน
     * ไม่ขยับจุดที่ดูอยู่ และไม่ขยับตำแหน่งล่าสุดของผู้เล่น
     */
    public boolean setDone(int i, boolean on) {
        if (i < 0 || i >= pts.length || done[i] == on) return false;
        done[i] = on;
        doneVer++;
        return true;
    }

    /** ไปดูจุดนี้เลย (เก็บแล้วหรือยังก็ได้) ถ้าจุดอยู่นอกตัวกรอง ตัวกรองกลับเป็นทั้งหมด */
    public boolean goTo(int i) {
        if (i < 0 || i >= pts.length) return false;
        if (!match(i)) mask = ALL;
        atLock = false;
        cur = i;
        return true;
    }

    /**
     * ไปดูจุดลำดับที่ n (เริ่มที่ 1) ในบรรดาจุดตามตัวกรองปัจจุบัน เก็บแล้วหรือยังก็ได้ ไม่แตะเครื่องหมาย
     * เจ้าของสั่ง 4 ธ.ค. 2026: "ระบุลำดับกล่องได้ด้วยว่าจะดูกล่องที่เท่าไหร่ จากทั้งหมดที่ไม่ได้ lock ไว้"
     * เลขนอกช่วง 1 ถึง count() = ไม่ขยับ คืน false
     */
    public boolean goToPosition(int n) {
        if (n < 1) return false;
        int k = 0;
        for (int i = 0; i < pts.length; i++) {
            if (!match(i)) continue;
            if (++k == n) {
                atLock = false;
                cur = i;
                return true;
            }
        }
        return false;
    }

    /** จำนวนจุดตามตัวกรองที่มีรายละเอียดให้อ่านเพิ่ม (เครื่องหมาย ?) */
    public int countMore() {
        int n = 0;
        for (int i = 0; i < pts.length; i++) if (pts[i].more && match(i)) n++;
        return n;
    }

    public void setMask(int m) {
        int nm = (m & ALL) == 0 ? ALL : (m & ALL);
        if (nm == mask) return;
        mask = nm;
        atLock = false;
        if (cur >= 0 && match(cur)) return;
        // จุดที่ดูอยู่ไม่ตรงตัวกรองใหม่: ไปจุดยังไม่เก็บถัดไปตามเส้นทาง ไม่มีก็จุดแรกตามตัวกรอง
        int j = findTodo(cur < 0 ? 0 : cur);
        if (j >= 0) cur = j;
        else home();
    }

    /** ล้างความคืบหน้าของเมืองนี้ทั้งหมด */
    public void reset() {
        java.util.Arrays.fill(done, false);
        doneVer++;
        ref = null;
        refKey = null;
        atLock = false;
        cur = -1;
        home();
    }

    // ───────── อ่านสถานะ ─────────

    public int mask() {
        return mask;
    }

    public int doneVersion() {
        return doneVer;
    }

    /** บัญชีนี้ยังมีจุดที่ไม่เห็น จึงมีช่องล็อกต่อท้ายเส้นทาง (โหมดของสะสมไม่มีการล็อก) */
    public boolean hasLock() {
        return !city.collectMode && city.hidden > 0;
    }

    /** กำลังดูช่องล็อกอยู่ (current() เป็น null) */
    public boolean atLock() {
        return atLock;
    }

    /** ดัชนีของจุดที่ดูอยู่ในเส้นทาง หรือ -1 ถ้าไม่มีจุดตามตัวกรอง */
    public int index() {
        return atLock ? -1 : cur;
    }

    public Pt current() {
        return atLock || cur < 0 ? null : pts[cur];
    }

    public boolean currentDone() {
        return !atLock && cur >= 0 && done[cur];
    }

    public Pt at(int i) {
        return pts[i];
    }

    public int size() {
        return pts.length;
    }

    public boolean isDone(int i) {
        return done[i];
    }

    public boolean matches(int i) {
        return match(i);
    }

    public Ref ref() {
        return ref;
    }

    /** จำนวนจุดตามตัวกรองปัจจุบัน */
    public int count() {
        int n = 0;
        for (int i = 0; i < pts.length; i++) if (match(i)) n++;
        return n;
    }

    public int doneCount() {
        int n = 0;
        for (int i = 0; i < pts.length; i++) if (done[i] && match(i)) n++;
        return n;
    }

    /** เก็บแล้วทั้งหมด ไม่สนตัวกรอง (ใช้กับหน้าเลือกเมือง) */
    public int doneAll() {
        int n = 0;
        for (boolean d : done) if (d) n++;
        return n;
    }

    /** เหลืออีกกี่จุดตามตัวกรองปัจจุบัน */
    public int remaining() {
        return count() - doneCount();
    }

    /** ลำดับของจุดที่ดูอยู่ในบรรดาจุดตามตัวกรอง เริ่มที่ 1 (0 = ไม่มีจุด) */
    public int position() {
        if (atLock) return count() + 1;
        if (cur < 0) return 0;
        int n = 0;
        for (int i = 0; i <= cur; i++) if (match(i)) n++;
        return n;
    }

    public int countCat(byte cat) {
        int n = 0;
        for (Pt p : pts) if (p.cat == cat) n++;
        return n;
    }

    public Guide guide() {
        Guide g = new Guide();
        Pt p = current();
        if (p == null || ref == null) return g;
        g.hasRef = true;
        g.dx = p.x - ref.x;
        g.dy = p.y - ref.y;
        g.dist = (int) Math.round(Math.sqrt((double) g.dx * g.dx + (double) g.dy * g.dy));
        if (p.hasZ && ref.hasZ) { g.hasDz = true; g.dz = p.z - ref.z; }
        String a = ref.where == null ? "" : ref.where;
        String b = p.where == null ? "" : p.where;
        if (!a.equals(b)) {
            if (!b.isEmpty()) g.enter = b;
            else g.leave = a;
        }
        return g;
    }

    /** จุดที่ยังไม่เก็บถัด ๆ ไปตามเส้นทาง (ไม่รวมจุดที่ดูอยู่) ใช้วาดเส้นบนแผนที่ย่อ */
    public List<Integer> upcoming(int max) {
        List<Integer> out = new ArrayList<Integer>();
        if (atLock || cur < 0) return out;
        int n = pts.length;
        for (int s = 1; s < n && out.size() < max; s++) {
            int j = (cur + s) % n;
            if (!done[j] && match(j)) out.add(j);
        }
        return out;
    }

    // ───────── สำหรับบันทึกลงเครื่อง ─────────

    public List<String> doneKeys() {
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < pts.length; i++) if (done[i]) out.add(pts[i].key);
        return out;
    }

    public String refKey() {
        return refKey;
    }

    public String curKey() {
        return atLock ? LOCK_KEY : cur < 0 ? null : pts[cur].key;
    }
}
