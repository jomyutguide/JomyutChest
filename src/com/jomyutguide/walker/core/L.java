package com.jomyutguide.walker.core;

import java.util.Locale;

/**
 * ภาษาของแอป 3 ภาษาชุดเดียวกับเว็บ (ไทย อังกฤษ จีนตัวย่อ) เจ้าของสั่ง 4 ธ.ค. 2026 "App ต้องเลือก 3 ภาษาได้ด้วย เหมือนเว็บ"
 *
 * ข้อความของหน้าจอเขียนครบสามภาษาตรงจุดที่ใช้ `L.t("ไทย", "English", "中文")` ขาดภาษาไหน = คอมไพล์ไม่ผ่าน
 * ไม่ใช้ไฟล์ strings.xml ของ Android เพราะภาษาของแอปต้องเลือกเองได้ ไม่ตามภาษาของเครื่อง และปุ่มลอยเป็นหน้าต่างของ service
 * ข้อมูลของจุด (ชื่อ วิธีทำ) ไม่ได้แปลที่นี่ เว็บแปลมาให้ตามภาษาที่ขอ (`?lang=`) หลังตัดสิทธิ์แล้ว
 * ศัพท์เกม (หีบ ปริศนา ของสะสม สมาชิกกิลด์) ใช้คำเดียวกับไฟล์ภาษาของเว็บ
 */
public final class L {
    public static final int TH = 0, EN = 1, ZH = 2;
    private static volatile int cur = TH;

    private L() {
    }

    public static int get() {
        return cur;
    }

    public static void set(int lang) {
        cur = norm(lang);
    }

    public static int norm(int lang) {
        return lang == EN || lang == ZH ? lang : TH;
    }

    /** รหัสภาษาแบบที่เว็บใช้ใน `?lang=` กับชื่อไฟล์ */
    public static String code(int lang) {
        return lang == EN ? "en" : lang == ZH ? "zh" : "th";
    }

    /** ป้ายสั้นบนปุ่มเลือกภาษา เขียนด้วยภาษาของตัวเอง แบบเดียวกับเว็บ */
    public static String label(int lang) {
        return lang == EN ? "EN" : lang == ZH ? "中文" : "ไทย";
    }

    public static String t(String th, String en, String zh) {
        int l = cur;
        return l == EN ? en : l == ZH ? zh : th;
    }

    public static String pick(int lang, String th, String en, String zh) {
        return lang == EN ? en : lang == ZH ? zh : th;
    }

    /** ข้อความที่มีช่องเติมค่า (%d %s) */
    public static String f(String th, String en, String zh, Object... args) {
        return String.format(Locale.US, t(th, en, zh), args);
    }
}
