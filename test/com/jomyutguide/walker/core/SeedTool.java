package com.jomyutguide.walker.core;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;

/**
 * รันตอน build บนคอม (ไม่ได้อยู่ในเส้นทางทำงานของแอป): แปลงคำตอบของเว็บที่ดึงมาแบบไม่ล็อกอิน
 * เป็นไฟล์ชุดเริ่มต้นที่แอปเปิดได้ทันที ใช้ตัวแปลงตัวเดียวกับที่แอปใช้ตอนดึงสด
 *
 * สามภาษา: <เมือง>.json (ไทย) <เมือง>.en.json <เมือง>.zh.json ได้ <เมือง>.bin <เมือง>.en.bin <เมือง>.zh.bin
 * ทุกภาษาต้องมีจุดชุดเดียวกัน ลำดับเดียวกัน (สิทธิ์กับเส้นทางไม่ขึ้นกับภาษา) ไม่ตรง = หยุด
 * cities.tsv: รหัสเมือง ชื่อไทย จำนวนจุดทั้งเมือง จำนวนจุดในชุดนี้ จำนวนของสะสม ชื่ออังกฤษ ชื่อจีน
 *
 * ใช้: java ... SeedTool <โฟลเดอร์ json> <โฟลเดอร์ผลลัพธ์> <id1,id2,...>
 */
public final class SeedTool {
    private SeedTool() {
    }

    private static final Charset UTF8 = Charset.forName("UTF-8");

    public static void main(String[] a) throws IOException {
        File in = new File(a[0]);
        File out = new File(a[1]);
        if (!out.isDirectory() && !out.mkdirs()) throw new IOException("สร้างโฟลเดอร์ไม่ได้ " + out);
        StringBuilder index = new StringBuilder();
        int cities = 0, points = 0, collect = 0, more = 0, imgs = 0;
        for (String id : a[2].split(",")) {
            if (id.isEmpty()) continue;
            CityData c = one(in, out, id, L.TH, null);
            CityData en = one(in, out, id, L.EN, c);
            CityData zh = one(in, out, id, L.ZH, c);
            index.append(c.id).append('\t').append(tsv(c.name)).append('\t').append(c.total).append('\t')
                    .append(c.pts.length).append('\t').append(c.col.length).append('\t').append(tsv(en.name)).append('\t').append(tsv(zh.name)).append('\n');
            cities++;
            points += c.pts.length;
            collect += c.col.length;
            for (Pt p : c.pts) {
                if (p.more) more++;
                if (p.imgs != null) imgs++;
            }
        }
        FileOutputStream o = new FileOutputStream(new File(out, "cities.tsv"));
        o.write(index.toString().getBytes(UTF8));
        o.close();
        System.out.println("SEED " + cities + " เมือง 3 ภาษา " + points + " จุด (มีรายละเอียดให้อ่าน " + more + " มีภาพประกอบ " + imgs + ") ของสะสม " + collect + " จุด");
    }

    /** แปลงหนึ่งเมืองหนึ่งภาษา base = ชุดไทยของเมืองเดียวกัน ใช้เทียบว่าภาษาอื่นได้จุดชุดเดียวกัน */
    private static CityData one(File in, File out, String id, int lang, CityData base) throws IOException {
        String suffix = lang == L.TH ? "" : "." + L.code(lang);
        File f = new File(in, id + suffix + ".json");
        if (!f.isFile()) throw new IOException("ไม่มีไฟล์ " + f + " (รัน node App/tools/make-seed.mjs ใหม่)");
        String json = new String(readAll(new FileInputStream(f)), UTF8);
        CityData c = Transform.fromApi(json, f.lastModified(), lang);
        if (!"public".equals(c.tier)) throw new IOException(id + suffix + " ไม่ใช่ชุดสาธารณะ (" + c.tier + ") ห้ามใส่ในแอป");
        if (!id.equals(c.id)) throw new IOException("รหัสเมืองไม่ตรง " + id + " กับ " + c.id);
        if (c.name == null) throw new IOException(id + suffix + " ไม่มีชื่อเมือง");
        if (base != null) {
            if (c.pts.length != base.pts.length || c.col.length != base.col.length || c.hidden != base.hidden) {
                throw new IOException(id + suffix + " จำนวนจุดต่างจากชุดไทย");
            }
            for (int i = 0; i < c.pts.length; i++) {
                if (!c.pts[i].key.equals(base.pts[i].key)) throw new IOException(id + suffix + " ลำดับจุดต่างจากชุดไทยที่จุดที่ " + (i + 1));
            }
        }
        DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(new File(out, id + suffix + ".bin"))));
        c.write(o);
        o.close();
        return c;
    }

    private static String tsv(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ');
    }

    public static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream(1 << 16);
        byte[] buf = new byte[1 << 14];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return bo.toByteArray();
    }
}
