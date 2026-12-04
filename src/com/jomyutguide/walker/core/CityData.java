package com.jomyutguide.walker.core;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;

/** จุดทั้งหมดของเมืองหนึ่งที่ผู้ใช้คนนี้มีสิทธิ์เห็น เรียงตามเส้นทางเดินแล้ว เก็บลงเครื่องเป็นไฟล์เล็ก ๆ อ่านเร็ว */
public final class CityData {
    private static final int MAGIC = 0x4A4D4704; // เปลี่ยนเลขท้ายเมื่อรูปแบบไฟล์เปลี่ยน ไฟล์เก่าจะถูกทิ้งแล้วสร้างใหม่ (04 = มีภาษา ภาพประกอบ ธงมีรายละเอียด)
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final Pt[] NONE = new Pt[0];

    public String id;
    public String name;
    /** ระดับสิทธิ์ตอนที่ดึงชุดนี้มา: public / member / guild */
    public String tier;
    /**
     * บัญชีระดับไหนเป็นคนดึงชุดนี้ (public = ไม่ล็อกอิน ไม่งั้นเป็นชื่อระดับของบัญชี)
     * ใช้ตัดสินว่าแคชนี้ยังใช้กับผู้ใช้ปัจจุบันได้ไหม ระดับไม่ตรง = ต้องดึงใหม่
     */
    public String fetchedAs = "public";
    /** จำนวนจุดทั้งเมือง (ตัวเลขนี้เว็บเปิดให้ทุกคนเห็น) */
    public int total;
    /** จำนวนจุดที่ระดับนี้ยังไม่เห็น */
    public int hidden;
    /** เวลาที่ดึงข้อมูล (มิลลิวินาที) */
    public long fetchedAt;
    /** ภาษาของข้อความในชุดนี้ (L.TH L.EN L.ZH) ชื่อกับวิธีทำถูกแปลงเป็นข้อความสำเร็จตอนดึง เปลี่ยนภาษา = ต้องใช้ชุดของภาษานั้น */
    public int lang;
    /** จุดปริศนา (หีบ ปริศนา มอนสเตอร์) ตามลำดับเดิน */
    public Pt[] pts = NONE;

    /** จุดเก็บของสะสมประจำแมพ ตามลำดับเดิน (ว่าง = เมืองนี้ยังไม่มี) เปิดให้ทุกคน ไม่มีการล็อก */
    public Pt[] col = NONE;
    /** ชื่อของสะสมของเมืองนี้ เช่น แกนจิตล่มสลาย */
    public String colName;
    /** แลกที่ไหน กับเคล็ดลับการเก็บ (หลายบรรทัด) */
    public String colInfo;

    /** true = ตัวนี้เป็น "มุมมองโหมดของสะสม" (ดู collectView) ไม่ถูกเขียนลงไฟล์ */
    public boolean collectMode;

    /**
     * มุมมองสำหรับโหมดของสะสม: เมืองเดิม แต่รายการจุดเป็นจุดเก็บของสะสม ไม่มีจุดที่ล็อก
     * ตัวเดินเก็บ (Walker) ใช้ตัวนี้แทนเมืองจริง จึงไม่ต้องรู้เรื่องโหมด
     */
    public CityData collectView() {
        CityData v = new CityData();
        v.id = id;
        v.name = name;
        v.tier = tier;
        v.fetchedAs = fetchedAs;
        v.total = col.length;
        v.hidden = 0;
        v.fetchedAt = fetchedAt;
        v.lang = lang;
        v.pts = col;
        v.col = col;
        v.colName = colName;
        v.colInfo = colInfo;
        v.collectMode = true;
        return v;
    }

    public void write(DataOutputStream o) throws IOException {
        o.writeInt(MAGIC);
        ws(o, id);
        ws(o, name);
        ws(o, tier);
        ws(o, fetchedAs);
        o.writeInt(total);
        o.writeInt(hidden);
        o.writeLong(fetchedAt);
        o.writeByte(lang);
        wp(o, pts);
        wp(o, col);
        ws(o, colName);
        ws(o, colInfo);
        o.flush();
    }

    /** คืน null ถ้าไฟล์เป็นรูปแบบเก่าหรือเสีย ให้ผู้เรียกสร้างใหม่ */
    public static CityData read(DataInputStream in) {
        try {
            if (in.readInt() != MAGIC) return null;
            CityData c = new CityData();
            c.id = rs(in);
            c.name = rs(in);
            c.tier = rs(in);
            c.fetchedAs = rs(in);
            c.total = in.readInt();
            c.hidden = in.readInt();
            c.fetchedAt = in.readLong();
            c.lang = L.norm(in.readByte());
            c.pts = rp(in);
            c.col = rp(in);
            if (c.pts == null || c.col == null) return null;
            c.colName = rs(in);
            c.colInfo = rs(in);
            return c;
        } catch (IOException e) {
            return null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void wp(DataOutputStream o, Pt[] list) throws IOException {
        o.writeInt(list.length);
        for (Pt p : list) {
            ws(o, p.key);
            o.writeByte(p.cat);
            o.writeInt(p.x);
            o.writeInt(p.y);
            o.writeInt(p.z);
            o.writeBoolean(p.hasZ);
            ws(o, p.where);
            ws(o, p.title);
            ws(o, p.body);
            ws(o, p.imgs);
            o.writeBoolean(p.more);
        }
    }

    private static Pt[] rp(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > 100000) return null;
        Pt[] list = new Pt[n];
        for (int i = 0; i < n; i++) {
            Pt p = new Pt();
            p.key = rs(in);
            p.cat = in.readByte();
            p.x = in.readInt();
            p.y = in.readInt();
            p.z = in.readInt();
            p.hasZ = in.readBoolean();
            p.where = rs(in);
            p.title = rs(in);
            p.body = rs(in);
            p.imgs = rs(in);
            p.more = in.readBoolean();
            list[i] = p;
        }
        return list;
    }

    private static void ws(DataOutputStream o, String s) throws IOException {
        if (s == null) { o.writeInt(-1); return; }
        byte[] b = s.getBytes(UTF8);
        o.writeInt(b.length);
        o.write(b);
    }

    private static String rs(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0) return null;
        if (n > 1 << 20) throw new IOException("สตริงยาวผิดปกติ");
        byte[] b = new byte[n];
        in.readFully(b);
        return new String(b, UTF8);
    }
}
