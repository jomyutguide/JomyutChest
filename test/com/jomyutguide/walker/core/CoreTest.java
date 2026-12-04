package com.jomyutguide.walker.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.PrintStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * ตัวทดสอบแกนของแอปบน JVM (ไม่ต้องมีมือถือ) เรียกผ่าน `npm run app:check`
 *   unit            ทดสอบตัวอ่าน JSON ตัวตัดข้อความ ไฟล์แคช และสถานะเดินเก็บ
 *   dump <json>     พิมพ์คีย์ของจุดตามลำดับเส้นทาง ให้สคริปต์เทียบกับสูตรของเว็บ
 *   api <base>      ทดสอบล็อกอินกับการดึงเมือง กับเซิร์ฟเวอร์จำลองบนเครื่อง
 */
public final class CoreTest {
    private static int checks;

    private static void ok(boolean cond, String what) {
        checks++;
        if (!cond) throw new AssertionError("ไม่ผ่าน: " + what);
    }

    private static void eq(Object a, Object b, String what) {
        checks++;
        if (a == null ? b != null : !a.equals(b)) throw new AssertionError("ไม่ผ่าน: " + what + " ได้ [" + a + "] ควรเป็น [" + b + "]");
    }

    public static void main(String[] a) throws Exception {
        PrintStream out = new PrintStream(System.out, true, "UTF-8");
        if (a[0].equals("unit")) {
            unit();
            out.println("UNIT ok " + checks);
        } else if (a[0].equals("dump")) {
            String json = new String(SeedTool.readAll(new FileInputStream(new File(a[1]))), Charset.forName("UTF-8"));
            long t = System.nanoTime();
            CityData c = Transform.fromApi(json, 1L);
            long ms = (System.nanoTime() - t) / 1000000;
            StringBuilder b = new StringBuilder();
            int withText = 0;
            for (Pt p : c.pts) {
                b.append(p.key).append('\n');
                if (p.title != null || p.body != null) withText++;
            }
            out.print(b);
            out.println("#" + c.id + " " + c.tier + " n=" + c.pts.length + " total=" + c.total + " hidden=" + c.hidden + " text=" + withText + " ms=" + ms);
        } else if (a[0].equals("api")) {
            api(a[1], a[2]);
            out.println("API ok " + checks);
        } else if (a[0].equals("appdoor")) {
            appDoor(a[1], java.util.Base64.getDecoder().decode(a[2]), a[3]);
            out.println("แอปเซ็นแล้วเว็บรับ " + checks + " ข้อ");
        } else if (a[0].equals("appfallback")) {
            Api f = new Api(a[1]);
            f.appKey = java.util.Base64.getDecoder().decode(a[2]);
            f.appVersion = 2;
            CityData c = Transform.fromApi(f.city("hangzhou"), 1L);
            eq(c.tier, "public", "เว็บยังไม่มีประตูของแอป ต้องตกไปใช้ทางของเว็บ");
            eq(String.valueOf(c.pts.length - orphanCount(c)), a[3], "จำนวนจุดจากทางสำรอง");
            out.println("ทางสำรอง " + checks + " ข้อ");
        }
    }

    private static Pt pt(String key, int cat, int x, int y, int z) {
        Pt p = new Pt();
        p.key = key;
        p.cat = (byte) cat;
        p.x = x;
        p.y = y;
        p.z = z;
        p.hasZ = true;
        return p;
    }

    private static String keys(Pt[] list) {
        StringBuilder b = new StringBuilder();
        for (Pt p : list) b.append(b.length() > 0 ? "," : "").append(p.key);
        return b.toString();
    }

    private static CityData city() {
        CityData c = new CityData();
        c.id = "t";
        c.name = "ทดสอบ";
        c.tier = "public";
        c.total = 10;
        c.hidden = 0; // ไม่มีจุดที่ล็อก (ชุดทดสอบช่องล็อกตั้งเองเป็น 4)
        c.fetchedAt = 123L;
        c.pts = new Pt[] {
            pt("a", Pt.CHEST, 0, 0, 10), pt("b", Pt.PUZZLE, 10, 0, 10), pt("c", Pt.CHEST, 20, 0, 30),
            pt("d", Pt.MONSTER, 30, 0, 30), pt("e", Pt.CHEST, 40, 0, 30), pt("f", Pt.PUZZLE, 50, 0, 30),
        };
        c.pts[3].where = "ถ้ำ";
        c.pts[1].title = "ชื่อ";
        c.pts[1].body = "บรรทัด 1\nบรรทัด 2";
        return c;
    }

    @SuppressWarnings("unchecked")
    private static void unit() throws Exception {
        // ── ตัวอ่าน JSON ──
        Object j = MiniJson.parse(" {\"a\":[1,2.5,-3e2,true,false,null],\"s\":\"x\\n\\u0e01\\\"y\",\"o\":{\"k\":\"\"}} ");
        List<Object> arr = MiniJson.arr(MiniJson.get(j, "a"));
        eq(arr.size(), 6, "จำนวนสมาชิก");
        eq(MiniJson.num(arr.get(2), 0), -300.0, "เลขยกกำลัง");
        ok(MiniJson.bool(arr.get(3)) && !MiniJson.bool(arr.get(4)) && arr.get(5) == null, "จริง เท็จ ว่าง");
        eq(MiniJson.str(j, "s"), "x\nก\"y", "สตริงมี escape");
        ok(MiniJson.str(MiniJson.get(j, "o"), "k") == null, "สตริงว่างนับเป็นไม่มี");
        eq(MiniJson.parse(MiniJson.quote("a\"b\\c\nก")), "a\"b\\c\nก", "quote แล้วอ่านกลับได้ค่าเดิม");
        boolean threw = false;
        try { MiniJson.parse("{\"a\":1,}"); } catch (IllegalArgumentException e) { threw = true; }
        ok(threw, "JSON เสียต้องโยนข้อผิดพลาด");

        // ── ตัดชื่อจีนในวงเล็บ ──
        eq(Transform.clean("ทะเลสาบซีหู (西湖)"), "ทะเลสาบซีหู", "ตัดวงเล็บจีน");
        eq(Transform.clean("**ได้**: ไข่มุก (千机珠·奇) ×2 ที่ `10,20`"), "ได้: ไข่มุก ×2 ที่ 10,20", "ตัดเครื่องหมายจัดรูปแบบ");
        eq(Transform.clean("อนุสรณ์ (หนึ่ง) (无朽丰碑（一）)"), "อนุสรณ์ (หนึ่ง)", "วงเล็บไทยต้องอยู่ วงเล็บจีนซ้อนต้องหาย");
        ok(Transform.clean("  ") == null && Transform.clean(null) == null, "ว่างคืน null");

        // ── ไฟล์แคชเขียนแล้วอ่านกลับ ──
        CityData c = city();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        c.write(new DataOutputStream(bo));
        CityData r = CityData.read(new DataInputStream(new ByteArrayInputStream(bo.toByteArray())));
        ok(r != null, "อ่านแคชได้");
        eq(r.name, "ทดสอบ", "ชื่อเมือง");
        eq(r.pts.length, 6, "จำนวนจุด");
        eq(r.pts[1].body, "บรรทัด 1\nบรรทัด 2", "วิธีทำหลายบรรทัด");
        eq(r.pts[3].where, "ถ้ำ", "ฉากย่อย");
        ok(r.pts[0].title == null && r.pts[0].hasZ && r.pts[2].z == 30, "ค่าว่างกับความสูง");
        ok(CityData.read(new DataInputStream(new ByteArrayInputStream(new byte[] {1, 2, 3, 4, 5}))) == null, "ไฟล์เสียคืน null");

        // ── เดินเก็บ: ลูกศรเลื่อนดู กับปุ่มเก็บแล้วที่กดซ้ำได้ ──
        Walker w = new Walker(city(), null, null, Walker.ALL, null);
        eq(w.current().key, "a", "เริ่มที่จุดแรก");
        ok(!w.guide().hasRef, "จุดแรกยังไม่มีตำแหน่งอ้างอิง");
        eq(w.position(), 1, "ลำดับของจุดที่ดูอยู่");
        ok(w.toggleCurrent(), "กดเก็บแล้ว");
        ok(w.currentDone() && w.current().key.equals("a"), "ติ๊กแล้วจุดที่ดูอยู่ไม่ขยับ");
        eq(w.refKey(), "a", "จำว่าผู้เล่นอยู่ที่จุดที่เพิ่งติ๊ก");
        ok(!w.toggleCurrent(), "กดซ้ำ = ยังไม่เก็บ");
        ok(!w.currentDone() && w.doneAll() == 0, "เอาติ๊กออกแล้ว");
        w.toggleCurrent();
        ok(w.step(1), "ลูกศรขวา");
        eq(w.current().key, "b", "ไปจุดถัดไป");
        Walker.Guide g = w.guide();
        ok(g.hasRef && g.dx == 10 && g.dy == 0 && g.dist == 10 && g.hasDz && g.dz == 0, "คำแนะนำจากจุดที่เพิ่งเก็บ");
        ok(w.step(-1), "ลูกศรซ้าย");
        ok(w.current().key.equals("a") && w.currentDone(), "ย้อนดูจุดที่เก็บแล้ว เครื่องหมายยังอยู่");
        eq(w.doneAll(), 1, "เลื่อนดูไม่แตะเครื่องหมาย");
        ok(w.step(-1) && w.current().key.equals("f"), "ซ้ายจากจุดแรกวนไปจุดสุดท้าย");
        ok(w.step(1) && w.current().key.equals("a"), "ขวาจากจุดสุดท้ายวนกลับจุดแรก");

        // ปุ่มลอย: ติ๊กแล้วไปจุดยังไม่เก็บถัดไป
        ok(w.nextTodo() && w.current().key.equals("b"), "ไปจุดยังไม่เก็บถัดไป");
        ok(w.collect() && !w.collect(), "ติ๊กได้ครั้งเดียว");
        w.step(1);
        eq(w.current().key, "c", "เลื่อนผ่านโดยไม่เก็บ");
        eq(w.guide().dz, 20, "ต่างระดับ");
        w.step(1);
        eq(w.guide().enter, "ถ้ำ", "ต้องเข้าฉากย่อย");
        w.collect();
        w.step(1);
        eq(w.guide().leave, "ถ้ำ", "ต้องออกจากฉากย่อย");
        w.collect();
        ok(w.nextTodo() && w.current().key.equals("f"), "ไปต่อจุดสุดท้าย");
        w.collect();
        ok(w.nextTodo() && w.current().key.equals("c"), "ถึงปลายทางแล้ววนกลับมาจุดที่ยังไม่เก็บ");
        eq(w.remaining(), 1, "เหลือ 1");
        w.collect();
        eq(w.remaining(), 0, "เก็บครบ");
        ok(!w.nextTodo() && w.current().key.equals("c") && w.currentDone(), "ไม่เหลือแล้ว จุดที่ดูอยู่ไม่ขยับ");
        ok(w.step(1) && w.current().key.equals("d"), "เก็บครบแล้วยังเลื่อนดูได้");

        // ตัวกรอง
        w = new Walker(city(), null, null, 1 << Pt.CHEST, null);
        eq(w.count(), 3, "กรองเฉพาะหีบ");
        ok(w.step(1) && w.current().key.equals("c"), "ลูกศรข้ามจุดที่ไม่ใช่หีบ");
        eq(w.position(), 2, "ลำดับนับเฉพาะจุดตามตัวกรอง");
        w.setMask(1 << Pt.PUZZLE);
        eq(w.current().key, "f", "เปลี่ยนตัวกรองแล้วไปจุดยังไม่เก็บถัดไปตามเส้นทาง");
        w.setMask(0);
        eq(w.mask(), Walker.ALL, "ตัวกรองว่างเท่ากับทั้งหมด");
        eq(w.current().key, "f", "ตัวกรองกว้างขึ้น จุดที่ดูอยู่ไม่ขยับ");

        // เริ่มจากจุดใกล้ตัว
        w = new Walker(city(), null, null, Walker.ALL, null);
        ok(w.jumpNear(41, 3), "กระโดดไปจุดใกล้สุด");
        eq(w.current().key, "e", "จุดใกล้ 41,3 คือ e");
        g = w.guide();
        ok(g.hasRef && g.dx == -1 && g.dy == -3 && !g.hasDz, "อ้างอิงจากพิกัดที่พิมพ์ ไม่มีความสูง");
        ok(w.refKey() == null, "พิกัดที่พิมพ์เองไม่มีคีย์");
        w.toggleDone(4);
        ok(w.jumpNear(41, 3) && w.current().key.equals("f"), "กระโดดข้ามจุดที่เก็บแล้ว");

        // โหลดกลับจากที่บันทึก
        w = new Walker(city(), Arrays.asList("a", "c", "zzz"), "e", Walker.ALL, null);
        eq(w.current().key, "e", "จำจุดที่ดูอยู่");
        eq(w.doneAll(), 2, "คีย์ที่ไม่มีแล้วถูกทิ้ง");
        eq(w.doneKeys(), Arrays.asList("a", "c"), "จำจุดที่เก็บ");
        eq(w.upcoming(2), Arrays.asList(5, 1), "จุดถัดไปข้ามจุดที่เก็บแล้ว");
        w = new Walker(city(), Arrays.asList("a"), "a", Walker.ALL, null);
        eq(w.current().key, "b", "จุดที่ค้างไว้เก็บไปแล้ว เดินต่อที่จุดยังไม่เก็บถัดไป");
        w = new Walker(city(), Arrays.asList("a", "b", "c", "d", "e", "f"), "c", Walker.ALL, null);
        ok(w.current().key.equals("c") && w.remaining() == 0, "เก็บครบแล้วเปิดกลับมายังดูจุดเดิมได้");
        w = new Walker(city(), Arrays.asList("a"), "b", Walker.ALL, "a");
        ok(w.guide().hasRef && w.guide().dx == 10 && w.guide().dist == 10, "เปิดใหม่แล้วยังบอกทางจากจุดก่อนได้");
        ok(new Walker(city(), null, null, Walker.ALL, "ไม่มีคีย์นี้").ref() == null, "คีย์ตำแหน่งที่ไม่มีแล้วถูกทิ้ง");
        w.reset();
        ok(w.doneAll() == 0 && w.current().key.equals("a") && w.ref() == null, "ล้างความคืบหน้า");

        // หน้ารายการ: ติ๊กจุดใดก็ได้ ไปดูจุดที่เลือก
        w = new Walker(city(), null, null, Walker.ALL, null);
        ok(w.toggleDone(4), "ติ๊กจุดอื่นจากรายการ");
        ok(w.isDone(4) && w.current().key.equals("a") && w.ref() == null, "ติ๊กจากรายการไม่ขยับจุดที่ดูอยู่และตำแหน่งล่าสุด");
        ok(!w.toggleDone(4) && !w.isDone(4), "เอาติ๊กออกจากรายการ");
        ok(w.goTo(4) && w.current().key.equals("e"), "ไปดูจุดที่เลือก");
        w.toggleDone(4);
        ok(w.goTo(4) && w.currentDone(), "ไปดูจุดที่เก็บแล้วได้");
        ok(!w.goTo(99) && !w.toggleDone(-1), "ดัชนีที่ไม่มีจริงไม่มีผล");
        w = new Walker(city(), null, null, 1 << Pt.CHEST, null);
        ok(w.goTo(1) && w.mask() == Walker.ALL, "เลือกจุดนอกตัวกรองแล้วตัวกรองกลับเป็นทั้งหมด");

        // เมืองว่าง กับเมืองที่ไม่มีจุดชนิดที่กรอง
        CityData e = city();
        e.pts = new Pt[0];
        w = new Walker(e, null, null, Walker.ALL, null);
        ok(w.current() == null && !w.jumpNear(1, 1) && w.count() == 0, "เมืองไม่มีจุดไม่พัง");
        ok(!w.step(1) && !w.toggleCurrent() && !w.nextTodo() && !w.collect() && w.position() == 0, "เมืองว่างกดอะไรก็ไม่มีผล");
        CityData one = city();
        one.pts = new Pt[] {pt("x", Pt.CHEST, 1, 1, 1)};
        w = new Walker(one, null, null, 1 << Pt.MONSTER, null);
        ok(w.current() == null && w.count() == 0, "ไม่มีจุดชนิดที่กรอง");
        w.setMask(Walker.ALL);
        ok(w.current() != null && !w.step(1), "จุดเดียวเลื่อนไม่ได้");

        // ── ช่องล็อกท้ายเส้นทาง (บัญชีที่ยังมีจุดไม่เห็น) ──
        CityData lc = city();
        lc.hidden = 4;
        w = new Walker(lc, null, null, Walker.ALL, null);
        ok(w.hasLock() && !w.atLock() && w.current().key.equals("a"), "มีช่องล็อก แต่เริ่มที่จุดแรกตามปกติ");
        ok(w.step(-1) && w.atLock() && w.current() == null, "ซ้ายจากจุดแรก = ช่องล็อก");
        eq(w.curKey(), Walker.LOCK_KEY, "คีย์ของช่องล็อก");
        ok(w.index() == -1 && !w.currentDone() && w.position() == 7, "ช่องล็อกไม่ใช่จุดจริง");
        ok(!w.collect() && !w.toggleCurrent() && w.doneAll() == 0, "ติ๊กที่ช่องล็อกไม่ได้");
        ok(w.step(-1) && !w.atLock() && w.current().key.equals("f"), "ซ้ายจากช่องล็อก = จุดสุดท้าย");
        ok(w.step(1) && w.atLock(), "ขวาจากจุดสุดท้าย = ช่องล็อก");
        ok(w.step(1) && !w.atLock() && w.current().key.equals("a"), "ขวาจากช่องล็อก = วนไปจุดแรก");
        w.goTo(5);
        w.collect();
        ok(w.nextTodo() && w.atLock(), "เก็บจุดสุดท้ายแล้วไปต่อ = ช่องล็อก ไม่วนกลับต้นทาง");
        ok(!w.nextTodo() && w.atLock(), "อยู่ช่องล็อกแล้วไปต่อไม่ได้");
        ok(w.upcoming(3).isEmpty() && !w.guide().hasRef, "ช่องล็อกไม่มีจุดถัดไปและไม่มีคำแนะนำทาง");
        ok(w.goTo(2) && !w.atLock() && w.current().key.equals("c"), "เลือกจุดจากรายการ = ออกจากช่องล็อก");
        ok(w.nextTodo() && w.current().key.equals("d"), "ยังมีจุดข้างหน้า ไปจุดนั้นก่อน");
        w = new Walker(lc, Arrays.asList("f"), Walker.LOCK_KEY, Walker.ALL, null);
        ok(w.atLock() && w.current() == null, "เปิดแอปกลับมายังอยู่ช่องล็อก");
        w = new Walker(city(), null, Walker.LOCK_KEY, Walker.ALL, null);
        ok(!w.hasLock() && !w.atLock() && w.current().key.equals("a"), "ได้สิทธิ์ครบแล้ว ช่องล็อกหายไป");
        w = new Walker(lc, null, null, 1 << Pt.CHEST, null);
        w.goTo(4);
        ok(w.step(1) && w.atLock(), "หีบใบสุดท้ายตามตัวกรอง แล้วขวา = ช่องล็อก");
        w.setMask(Walker.ALL);
        ok(!w.atLock() && w.current() != null, "เปลี่ยนตัวกรองแล้วออกจากช่องล็อก");
        w = new Walker(lc, null, null, Walker.ALL, null);
        ok(w.step(-1) && w.atLock() && w.jumpNear(41, 3) && !w.atLock() && w.current().key.equals("e"), "เริ่มจากจุดใกล้ตัว = ออกจากช่องล็อก");
        w.step(-1);
        w.step(-1);
        w.step(-1);
        w.step(-1);
        w.step(-1);
        ok(w.atLock(), "ย้อนจนถึงจุดแรกแล้วย้อนอีก = ช่องล็อก");
        w.reset();
        ok(!w.atLock() && w.current().key.equals("a"), "ล้างความคืบหน้าแล้วกลับจุดแรก");

        // ── โหมดของสะสม ──
        CityData cc = city();
        cc.hidden = 4;
        cc.col = new Pt[] {pt("col-1", Pt.COLLECT, 5, 5, 1), pt("col-2", Pt.COLLECT, 15, 5, 1), pt("col-3", Pt.COLLECT, 25, 5, 1)};
        cc.colName = "ของทดสอบ";
        cc.colInfo = "แลกที่ร้าน";
        bo = new ByteArrayOutputStream();
        cc.write(new DataOutputStream(bo));
        r = CityData.read(new DataInputStream(new ByteArrayInputStream(bo.toByteArray())));
        ok(r != null && r.col.length == 3 && r.col[1].cat == Pt.COLLECT && r.pts.length == 6, "แคชเก็บจุดของสะสมคู่กับจุดปริศนา");
        ok("ของทดสอบ".equals(r.colName) && "แลกที่ร้าน".equals(r.colInfo), "แคชเก็บชื่อกับที่แลกของสะสม");
        CityData v = r.collectView();
        ok(v.collectMode && v.hidden == 0 && v.pts.length == 3 && v.total == 3 && v.id.equals("t") && !r.collectMode, "มุมมองโหมดของสะสม");
        w = new Walker(v, Arrays.asList("col-2", "a"), null, 1 << Pt.CHEST, null);
        ok(!w.hasLock(), "ของสะสมไม่มีช่องล็อก");
        eq(w.count(), 3, "ตัวกรองชนิดไม่มีผลกับของสะสม");
        eq(w.doneAll(), 1, "จำเฉพาะคีย์ของสะสม");
        ok(w.current().key.equals("col-1") && w.collect() && w.nextTodo() && w.current().key.equals("col-3"), "เดินเก็บของสะสม ข้ามชิ้นที่เก็บแล้ว");
        ok(w.step(1) && w.current().key.equals("col-1") && !w.atLock(), "ของสะสมวนรอบได้ ไม่มีช่องล็อก");
        ok(new Walker(city().collectView(), null, null, Walker.ALL, null).current() == null, "เมืองที่ยังไม่มีของสะสมไม่พัง");

        // ── คำตอบของเว็บ: ลำดับเดินจากเซิร์ฟเวอร์ กับจุดของสะสม ──
        String js = "{\"id\":\"t\",\"nameTh\":\"ท\",\"isMember\":false,\"isGuild\":false,\"exploration\":{"
                + "\"chests\":[{\"id\":\"ch1\",\"coords\":[100,100],\"z\":5,\"how\":\"เปิดเลย\"}],"
                + "\"gamePoints\":{\"total\":5,\"hiddenCount\":2,\"order\":[\"gp-3\",\"ch1\",\"gp-1\",\"gp-2\"],"
                + "\"points\":[{\"sn\":1,\"cat\":\"chest\",\"coords\":[0,0],\"z\":1},{\"sn\":2,\"cat\":\"puzzle\",\"coords\":[1,0],\"z\":1},"
                + "{\"sn\":3,\"cat\":\"chest\",\"coords\":[2,0],\"z\":1}]},"
                + "\"collect\":{\"nameTh\":\"ลูกสน (松果)\",\"exchange\":\"แลกที่ **ร้าน**\",\"tip\":\"เก็บให้ครบ\",\"walk\":[3,1,2],"
                + "\"points\":[{\"no\":1,\"coords\":[9,9],\"z\":2,\"where\":\"ย่านเหนือ (北)\"},{\"no\":2,\"coords\":[8,8]},"
                + "{\"no\":3,\"coords\":[7,7],\"z\":4,\"note\":\"อยู่บนหลังคา\"}]}}}";
        CityData tc = Transform.fromApi(js, 1L);
        eq(keys(tc.pts), "gp-3,ch1,gp-1,gp-2", "เรียงตามลำดับเดินของเซิร์ฟเวอร์ รวมจุดที่ทำมือ");
        eq(tc.hidden, 2, "จำนวนจุดที่ล็อก");
        eq(keys(tc.col), "col-3,col-1,col-2", "ของสะสมเรียงตามลำดับเดินของเซิร์ฟเวอร์");
        eq(tc.colName, "ลูกสน", "ชื่อของสะสม ตัดชื่อจีน");
        eq(tc.colInfo, "แลกที่ ร้าน\nเก็บให้ครบ", "ที่แลกกับเคล็ดลับ");
        eq(tc.col[0].title, "ชิ้นที่ 3", "ชื่อชิ้น");
        eq(tc.col[0].body, "อยู่บนหลังคา", "หมายเหตุของชิ้น");
        eq(tc.col[1].body, "ย่านเหนือ", "ย่านของชิ้น");
        ok(tc.col[2].body == null && !tc.col[2].hasZ && tc.col[0].hasZ && tc.col[0].z == 4, "ชิ้นที่ไม่มีความสูง");
        ok(tc.col[1].where == null && tc.col[1].cat == Pt.COLLECT, "ของสะสมไม่ใช้ช่องฉากย่อย");
        CityData t2 = Transform.fromApi(js.replace("\"gp-3\",\"ch1\",", "\"gp-3\","), 1L);
        ok(t2.pts.length == 4 && t2.pts[0].key.equals("gp-1"), "ลำดับจากเซิร์ฟเวอร์ไม่ครบ ถอยไปเรียงเอง");
        CityData t3 = Transform.fromApi(js.replace("\"walk\":[3,1,2],", "\"walk\":[3,3,2],"), 1L);
        ok(t3.col.length == 3 && !keys(t3.col).equals("col-3,col-3,col-2"), "ลำดับของสะสมผิดรูป ถอยไปเรียงเอง");
        CityData t4 = Transform.fromApi(js.replace("\"collect\":{", "\"x\":{"), 1L);
        ok(t4.col.length == 0 && t4.colName == null && t4.pts.length == 4, "เมืองที่ยังไม่มีของสะสม");

        // ── ไปดูจุดลำดับที่ระบุ (จากจุดที่บัญชีนี้เห็นตามตัวกรอง) ──
        w = new Walker(city(), null, null, Walker.ALL, null);
        ok(w.goToPosition(4) && w.current().key.equals("d") && w.position() == 4, "ไปจุดลำดับที่ 4");
        ok(!w.goToPosition(0) && !w.goToPosition(7) && !w.goToPosition(-3) && w.current().key.equals("d"), "เลขนอกช่วงไม่ขยับ");
        w = new Walker(city(), Arrays.asList("c"), null, 1 << Pt.CHEST, null);
        ok(w.goToPosition(2) && w.current().key.equals("c") && w.currentDone() && w.doneAll() == 1, "ลำดับนับเฉพาะจุดตามตัวกรอง ไปดูจุดที่เก็บแล้วได้ ไม่แตะเครื่องหมาย");
        ok(!w.goToPosition(4) && w.mask() == (1 << Pt.CHEST), "เกินจำนวนตามตัวกรอง ตัวกรองไม่ถูกแตะ");
        CityData lk = city();
        lk.hidden = 4;
        w = new Walker(lk, null, Walker.LOCK_KEY, Walker.ALL, null);
        ok(w.atLock() && w.goToPosition(6) && !w.atLock() && w.current().key.equals("f"), "ระบุลำดับ = ออกจากช่องล็อก");
        ok(!w.goToPosition(7) && w.count() == 6, "ช่องล็อกไม่ใช่ลำดับที่เลือกได้ (เลือกได้เฉพาะจุดที่ไม่ได้ล็อก)");

        // ── สามภาษา ภาพประกอบ และธงมีรายละเอียดให้อ่าน (เครื่องหมาย ?) ──
        String jl = "{\"id\":\"t\",\"nameTh\":\"เมืองทดสอบ (测试城)\",\"nameThServer\":\"เมืองทดสอบ\",\"nameEn\":\"Test City\",\"nameZh\":\"测试城\",\"isMember\":false,\"isGuild\":false,\"exploration\":{\"puzzleKinds\":[{\"id\":\"pk1\",\"nameTh\":\"ผีเสื้อ\",\"nameEn\":\"Butterfly\",\"nameZh\":\"迷蝶\",\"how\":\"ตามผีเสื้อ\",\"image\":{\"src\":\"/images/guide/explore/b.webp\",\"w\":64,\"h\":64}}],\"puzzles\":[{\"id\":\"pz1\",\"nameTh\":\"ถ้ำเหนือ\",\"nameEnOurs\":\"North Cave\",\"nameZh\":\"山洞·北\",\"coords\":[5,5],\"z\":3,\"note\":\"ข้างในมีของ (里面)\",\"images\":[{\"src\":\"/images/guide/a.webp\",\"w\":800,\"h\":400,\"caption\":\"ภาพ **หนึ่ง**\"},{\"src\":\"https://evil.example/x.webp\",\"w\":1,\"h\":1},{\"src\":\"/images/../secret.webp\",\"w\":1,\"h\":1}]}],\"chests\":[{\"id\":\"ch1\",\"coords\":[100,100],\"z\":5,\"how\":\"เปิดเลย\",\"kinds\":[\"pk1\"],\"area\":\"ทะเลสาบ\"},{\"id\":\"ch2\",\"coords\":[200,200],\"password\":\"1234\",\"how\":\"ใส่รหัส\"}],\"bosses\":[{\"id\":\"b1\",\"nameTh\":\"บอสป่า\",\"nameEn\":\"Wild Boss\",\"nameZh\":\"野王\"}],\"gamePoints\":{\"total\":6,\"hiddenCount\":1,\"order\":[\"gp-1\",\"gp-2\",\"gp-3\",\"gp-4\",\"ch2\"],\"points\":[{\"sn\":1,\"cat\":\"chest\",\"coords\":[0,0],\"z\":1},{\"sn\":2,\"cat\":\"puzzle\",\"coords\":[1,0],\"z\":1,\"has\":\"pz1\"},{\"sn\":3,\"cat\":\"monster\",\"coords\":[2,0],\"z\":1,\"has\":\"b1\"},{\"sn\":4,\"cat\":\"chest\",\"coords\":[3,0],\"has\":\"ch1\"}]},\"collect\":{\"nameTh\":\"ลูกสน (松果)\",\"nameEn\":\"Pinecone\",\"nameZh\":\"松果\",\"walk\":[1,2],\"points\":[{\"no\":1,\"coords\":[9,9],\"where\":\"บนหลังคา\"},{\"no\":2,\"coords\":[8,8],\"where\":\"ใต้สะพาน\",\"note\":\"ต้องดำน้ำ\"}]}}}";
        CityData th = Transform.fromApi(jl, 1L, L.TH);
        eq(keys(th.pts), "gp-1,gp-2,gp-3,gp-4,ch2", "ลำดับจากเซิร์ฟเวอร์");
        ok(th.lang == L.TH && "เมืองทดสอบ".equals(th.name), "ชื่อเมืองไทย ใช้ชื่อเซิร์ฟไทยก่อน");
        ok(!th.pts[0].more && th.pts[0].imgs == null && th.pts[0].title == null, "จุดพิกัดล้วนไม่มีเครื่องหมาย ?");
        eq(th.pts[1].title, "ถ้ำเหนือ", "ชื่อจุดที่มีวิธีทำ");
        eq(th.pts[1].body, "ข้างในมีของ", "วิธีทำ ตัดวงเล็บจีน");
        eq(th.pts[1].imgs, "/images/guide/a.webp\t800\t400\tภาพ หนึ่ง", "ภาพประกอบ: ทิ้งที่อยู่นอกเว็บกับที่อยู่ที่ไต่ขึ้นโฟลเดอร์");
        ok(th.pts[1].more, "จุดที่มีวิธีทำมีเครื่องหมาย ?");
        ok("บอสป่า".equals(th.pts[2].title) && !th.pts[2].more, "จุดที่มีแค่ชื่อบอส ไม่มีเครื่องหมาย ?");
        eq(th.pts[3].title, "หีบที่ต้องแก้กลไกก่อน", "ชื่อหีบที่มีกลไก");
        eq(th.pts[3].body, "บริเวณ ทะเลสาบ\nเปิดเลย\nวิธีเล่น ผีเสื้อ: ตามผีเสื้อ", "วิธีทำของหีบ รวมวิธีเล่นปริศนา");
        eq(th.pts[3].imgs, "/images/guide/explore/b.webp\t64\t64\tผีเสื้อ", "ภาพของวิธีเล่นปริศนาไปอยู่กับหีบ");
        ok("หีบใส่รหัส 1234".equals(th.pts[4].title) && th.pts[4].more && th.pts[4].imgs == null, "หีบใส่รหัส");
        ok(!th.col[0].more && "บนหลังคา".equals(th.col[0].body) && "ชิ้นที่ 1".equals(th.col[0].title), "ของสะสมที่มีแค่ย่าน ไม่มีเครื่องหมาย ?");
        ok(th.col[1].more && "ใต้สะพาน\nต้องดำน้ำ".equals(th.col[1].body), "ของสะสมที่มีหมายเหตุ มีเครื่องหมาย ?");
        eq(new Walker(th, null, null, Walker.ALL, null).countMore(), 3, "นับจุดที่มีรายละเอียดให้อ่าน");
        eq(new Walker(th, null, null, 1 << Pt.MONSTER, null).countMore(), 0, "นับตามตัวกรอง");

        CityData en = Transform.fromApi(jl, 1L, L.EN);
        ok(en.lang == L.EN && "Test City".equals(en.name), "ชื่อเมืองอังกฤษ");
        eq(en.pts[1].title, "North Cave", "ไม่มีชื่ออังกฤษทางการ ใช้ชื่อที่เราตั้ง");
        eq(en.pts[2].title, "Wild Boss", "ชื่อบอสอังกฤษ");
        eq(en.pts[3].title, "Chest requiring puzzle solution", "ชื่อหีบอังกฤษ คำเดียวกับเว็บ");
        ok(en.pts[3].body.startsWith("Area: ") && en.pts[3].body.contains("How to play Butterfly: "), "ป้ายที่แอปเติมเองเป็นอังกฤษ");
        eq(en.pts[4].title, "Password-locked chest 1234", "หีบใส่รหัสอังกฤษ");
        ok("Piece 2".equals(en.col[1].title) && "Pinecone".equals(en.colName), "ของสะสมอังกฤษ");
        eq(en.pts[3].imgs, "/images/guide/explore/b.webp\t64\t64\tButterfly", "คำบรรยายภาพตามภาษา");
        eq(keys(en.pts), keys(th.pts), "ภาษาไม่เปลี่ยนชุดจุดและลำดับ");

        CityData zh = Transform.fromApi(jl, 1L, L.ZH);
        ok(zh.lang == L.ZH && "测试城".equals(zh.name), "ชื่อเมืองจีน");
        eq(zh.pts[1].title, "山洞·北", "ชื่อจีน จุดกลางของชื่อเกมต้องอยู่");
        eq(zh.pts[1].body, "ข้างในมีของ (里面)", "ภาษาจีนไม่ตัดวงเล็บที่มีตัวจีน");
        ok("需先解开机关的宝箱".equals(zh.pts[3].title) && "第 1 件".equals(zh.col[0].title) && "松果".equals(zh.colName), "ป้ายจีน");
        eq(Transform.fromApi(jl, 1L).name, "เมืองทดสอบ", "ไม่ระบุภาษา = ไทย");
        eq(Transform.fromApi(jl, 1L, 99).lang, L.TH, "รหัสภาษาที่ไม่รู้จัก = ไทย");

        bo = new ByteArrayOutputStream();
        en.write(new DataOutputStream(bo));
        r = CityData.read(new DataInputStream(new ByteArrayInputStream(bo.toByteArray())));
        ok(r != null && r.lang == L.EN && r.pts[1].more && !r.pts[0].more, "แคชจำภาษากับธงมีรายละเอียด");
        eq(r.pts[1].imgs, en.pts[1].imgs, "แคชจำภาพประกอบ");
        ok(r.collectView().lang == L.EN && r.col[1].more, "มุมมองของสะสมได้ภาษาเดียวกัน");

        // ข้อความของหน้าจอตามภาษาที่เลือก
        int was = L.get();
        L.set(L.EN);
        ok("Chest".equals(Pt.catName(Pt.CHEST)) && "Collectible".equals(Pt.catName(Pt.COLLECT)) && "en".equals(L.code(L.get())), "ชื่อชนิดจุดอังกฤษ");
        eq(L.f("ก %d", "a %d of %s", "c %d", 3, "x"), "a 3 of x", "ข้อความที่มีช่องเติมค่า");
        L.set(L.ZH);
        ok("宝箱".equals(Pt.catName(Pt.CHEST)) && "中文".equals(L.label(L.ZH)) && "zh".equals(L.code(L.ZH)), "ชื่อชนิดจุดจีน");
        L.set(7);
        eq(L.get(), L.TH, "ภาษาที่ไม่รู้จักกลับเป็นไทย");
        L.set(was);

        // เส้นทาง: ลำดับต้องเป็นการเรียงสับเปลี่ยน และจุดเริ่มคือมุม x+y น้อยสุด
        Pt[] list = new Pt[40];
        long seed = 7;
        for (int i = 0; i < list.length; i++) {
            seed = (seed * 6364136223846793005L + 1442695040888963407L);
            int x = (int) ((seed >>> 33) % 500);
            seed = (seed * 6364136223846793005L + 1442695040888963407L);
            int y = (int) ((seed >>> 33) % 500);
            list[i] = pt("k" + i, i % 3, x, y, (i * 37) % 90);
        }
        int[] ord = RouteSort.order(list);
        boolean[] seen = new boolean[list.length];
        for (int i : ord) { ok(!seen[i], "ไม่ซ้ำ"); seen[i] = true; }
        int min = 0;
        for (int i = 1; i < list.length; i++) if (list[i].x + list[i].y < list[min].x + list[min].y) min = i;
        eq(ord[0], min, "จุดเริ่มของเส้นทาง");
    }

    private static void api(String base, String publicCount) throws Exception {
        Api a = new Api(base);
        // ยังไม่ล็อกอิน
        ok(a.me().username == null, "ยังไม่ล็อกอิน");
        CityData pub = Transform.fromApi(a.city("hangzhou"), 1L);
        eq(pub.tier, "public", "ไม่ล็อกอินได้ชุดสาธารณะ");
        eq(String.valueOf(pub.pts.length - orphanCount(pub)), publicCount, "จำนวนจุดชุดสาธารณะ");
        ok(pub.hidden > 0, "ชุดสาธารณะต้องบอกว่ายังมีจุดที่ซ่อน");

        // รหัสผิด
        Api.LoginResult r = a.login("guildy", "wrong");
        eq(r.state, Api.LoginResult.FAIL, "รหัสผิด");
        eq(r.message, "ชื่อผู้ใช้หรือรหัสผ่านไม่ถูกต้อง", "ข้อความจากเว็บ");
        ok(a.session == null, "รหัสผิดไม่ได้ session");

        // ล็อกอินธรรมดา
        r = a.login("guildy", "pw1 \"x\"");
        eq(r.state, Api.LoginResult.OK, "ล็อกอินสำเร็จ");
        eq(r.role, "guild", "ระดับสมาชิก");
        ok(a.session != null, "ได้ session");
        eq(a.me().role, "guild", "ถามสถานะได้ระดับเดิม");
        CityData full = Transform.fromApi(a.city("hangzhou"), 1L);
        eq(full.tier, "guild", "ล็อกอินกิลด์ได้ชุดเต็ม");
        eq(full.hidden, 0, "ชุดเต็มไม่มีจุดซ่อน");
        ok(full.pts.length > pub.pts.length, "ชุดเต็มมีจุดมากกว่า");
        a.logout();
        ok(a.session == null && a.me().username == null, "ออกจากระบบ");
        eq(Transform.fromApi(a.city("hangzhou"), 1L).tier, "public", "ออกแล้วกลับเป็นชุดสาธารณะ");
        eq(Transform.fromApi(a.city("hangzhou", L.EN), 1L, L.EN).pts.length, pub.pts.length, "ขอภาษาอังกฤษทางของเว็บได้จุดชุดเดียวกัน");

        // ยืนยัน 2 ชั้น
        r = a.login("twofa", "pw2");
        eq(r.state, Api.LoginResult.NEED_CODE, "ต้องกรอกรหัส 6 หลัก");
        ok(a.session == null, "ยังไม่ได้ session ก่อนกรอกรหัส");
        r = a.verify("000000");
        eq(r.state, Api.LoginResult.FAIL, "รหัส 6 หลักผิด");
        ok(r.message != null && r.message.startsWith("รหัสยืนยันไม่ถูกต้อง"), "ข้อความรหัสผิด");
        r = a.verify("123456");
        eq(r.state, Api.LoginResult.OK, "รหัส 6 หลักถูก");
        eq(r.role, "admin", "ระดับแอดมิน");
        ok(a.session != null, "ได้ session หลังยืนยัน");
        eq(a.verify("123456").state, Api.LoginResult.FAIL, "ใบท้าทายใช้ซ้ำไม่ได้");

        // แอดมินที่ยังไม่ตั้ง 2 ชั้น
        Api b = new Api(base);
        r = b.login("newadmin", "pw3");
        eq(r.state, Api.LoginResult.NEED_SETUP, "ต้องไปตั้งค่าบนเว็บก่อน");
        ok(b.session == null, "ไม่ได้ session");

        // เมืองที่ไม่มี กับเซิร์ฟเวอร์ที่ต่อไม่ได้
        boolean threw = false;
        try { a.city("nope"); } catch (java.io.IOException e) { threw = true; }
        ok(threw, "เมืองที่ไม่มีต้องแจ้งข้อผิดพลาด");
        Api dead = new Api("http://127.0.0.1:9");
        eq(dead.login("x", "y").state, Api.LoginResult.FAIL, "ต่อไม่ได้ไม่พัง");
        ok(dead.login("x", "y").message.startsWith("ต่อเว็บไม่ได้"), "ข้อความต่อไม่ได้");
    }

    /** แอปเซ็นคำขอเอง แล้วตัวตรวจลายเซ็นของเว็บตัวจริงเป็นคนตัดสิน (ประตูของเว็บในรอบนี้ถูกปิด) */
    private static void appDoor(String base, byte[] key, String publicCount) throws Exception {
        Api a = new Api(base);
        a.appKey = key;
        a.appVersion = 2;
        CityData pub = Transform.fromApi(a.city("hangzhou"), 1L);
        eq(pub.tier, "public", "ไม่ล็อกอิน ผ่านประตูของแอปได้ชุดสาธารณะ");
        eq(String.valueOf(pub.pts.length - orphanCount(pub)), publicCount, "จำนวนจุดชุดสาธารณะ");
        eq(a.login("guildy", "pw1 \"x\"").state, Api.LoginResult.OK, "ล็อกอิน");
        CityData full = Transform.fromApi(a.city("hangzhou"), 1L);
        eq(full.tier, "guild", "ล็อกอินกิลด์ ผ่านประตูของแอปได้ชุดเต็ม (ลายเซ็นผูกกับ session)");
        ok(full.pts.length > pub.pts.length, "ชุดเต็มมีจุดมากกว่า");
        // ขอข้อมูลภาษาอื่น: ลายเซ็นคิดจากเส้นทางล้วน เว็บต้องรับคำขอที่มี ?lang= ต่อท้าย
        eq(Transform.fromApi(a.city("hangzhou", L.EN), 1L, L.EN).tier, "guild", "ขอภาษาอังกฤษผ่านประตูของแอปได้");
        eq(Transform.fromApi(a.city("hangzhou", L.ZH), 1L, L.ZH).pts.length, full.pts.length, "ขอภาษาจีนได้จุดชุดเดียวกัน");

        // นาฬิกาของเครื่องเพี้ยน 20 นาที: ครั้งแรกโดนปฏิเสธ แล้วปรับตามเวลาเซิร์ฟเวอร์เอง
        a.clockOffset = 20L * 60 * 1000;
        eq(Transform.fromApi(a.city("hangzhou"), 1L).tier, "guild", "นาฬิกาเพี้ยนแล้วแก้เองได้");
        ok(Math.abs(a.clockOffset) < 60000, "ส่วนต่างเวลาถูกปรับกลับ");

        // กุญแจผิด (แอปที่ build เองหรือถูกเซ็นใหม่) ต้องไม่ได้อะไร และต้องไม่แอบไปใช้ทางอื่น
        Api bad = new Api(base);
        bad.appKey = new byte[32];
        bad.appVersion = 2;
        String msg = null;
        try { bad.city("hangzhou"); } catch (java.io.IOException e) { msg = e.getMessage(); }
        ok(msg != null && msg.startsWith("คำขอนี้ไม่ได้มาจากแอป"), "กุญแจผิดถูกปฏิเสธพร้อมข้อความจากเว็บ: " + msg);

        // แอปรุ่นเก่ากว่าที่เว็บยอมรับ
        Api old = new Api(base);
        old.appKey = key;
        old.appVersion = 1;
        msg = null;
        try { old.city("hangzhou"); } catch (java.io.IOException e) { msg = e.getMessage(); }
        eq(msg, "แอปรุ่นนี้เก่าเกินไป กรุณาอัปเดตแอป", "รุ่นเก่าได้ข้อความให้อัปเดต");

        msg = null;
        try { a.city("nope"); } catch (java.io.IOException e) { msg = e.getMessage(); }
        eq(msg, "ไม่พบเมืองนี้", "เมืองที่ไม่มี");
    }

    private static int orphanCount(CityData c) {
        int n = 0;
        for (Pt p : c.pts) if (!p.key.startsWith("gp-")) n++;
        return n;
    }
}
