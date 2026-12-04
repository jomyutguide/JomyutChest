package com.jomyutguide.walker.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ตัวอ่าน JSON ขนาดเล็ก ไม่พึ่งไลบรารี ใช้ได้ทั้งบน Android และบน JVM ตอนทดสอบ
 * ได้ผลเป็น Map / List / String / Double / Boolean / null
 */
public final class MiniJson {
    private final String s;
    private int i;

    private MiniJson(String s) {
        this.s = s;
    }

    public static Object parse(String text) {
        MiniJson p = new MiniJson(text);
        p.ws();
        Object v = p.val();
        p.ws();
        if (p.i != p.s.length()) throw p.err("มีข้อมูลเกินท้ายไฟล์");
        return v;
    }

    private IllegalArgumentException err(String m) {
        return new IllegalArgumentException("JSON " + m + " ที่ตำแหน่ง " + i);
    }

    private void ws() {
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '﻿') i++;
            else break;
        }
    }

    private Object val() {
        if (i >= s.length()) throw err("จบก่อนกำหนด");
        char c = s.charAt(i);
        if (c == '{') return obj();
        if (c == '[') return arr();
        if (c == '"') return str();
        if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
        if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
        if (s.startsWith("null", i)) { i += 4; return null; }
        return num();
    }

    private Map<String, Object> obj() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        i++;
        ws();
        if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
        while (true) {
            ws();
            if (i >= s.length() || s.charAt(i) != '"') throw err("ต้องเป็นชื่อคีย์");
            String k = str();
            ws();
            if (i >= s.length() || s.charAt(i) != ':') throw err("ขาด :");
            i++;
            ws();
            m.put(k, val());
            ws();
            if (i >= s.length()) throw err("จบก่อนกำหนด");
            char c = s.charAt(i++);
            if (c == '}') return m;
            if (c != ',') throw err("ขาด ,");
        }
    }

    private List<Object> arr() {
        List<Object> a = new ArrayList<Object>();
        i++;
        ws();
        if (i < s.length() && s.charAt(i) == ']') { i++; return a; }
        while (true) {
            ws();
            a.add(val());
            ws();
            if (i >= s.length()) throw err("จบก่อนกำหนด");
            char c = s.charAt(i++);
            if (c == ']') return a;
            if (c != ',') throw err("ขาด ,");
        }
    }

    private String str() {
        i++;
        int start = i;
        // ทางเร็ว: ไม่มี escape
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '"') { return s.substring(start, i++); }
            if (c == '\\') break;
            i++;
        }
        StringBuilder b = new StringBuilder(s.substring(start, i));
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == '"') return b.toString();
            if (c != '\\') { b.append(c); continue; }
            if (i >= s.length()) break;
            char e = s.charAt(i++);
            switch (e) {
                case 'n': b.append('\n'); break;
                case 't': b.append('\t'); break;
                case 'r': b.append('\r'); break;
                case 'b': b.append('\b'); break;
                case 'f': b.append('\f'); break;
                case 'u':
                    if (i + 4 > s.length()) throw err("\\u ไม่ครบ");
                    b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                    i += 4;
                    break;
                default: b.append(e);
            }
        }
        throw err("สตริงไม่ปิด");
    }

    private Double num() {
        int start = i;
        while (i < s.length()) {
            char c = s.charAt(i);
            if ((c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') i++;
            else break;
        }
        if (start == i) throw err("ไม่รู้จักค่า");
        return Double.valueOf(s.substring(start, i));
    }

    // ───────── ตัวช่วยหยิบค่า ─────────

    @SuppressWarnings("unchecked")
    public static Map<String, Object> obj(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : null;
    }

    @SuppressWarnings("unchecked")
    public static List<Object> arr(Object o) {
        return o instanceof List ? (List<Object>) o : new ArrayList<Object>();
    }

    public static Object get(Object o, String key) {
        Map<String, Object> m = obj(o);
        return m == null ? null : m.get(key);
    }

    /** สตริงที่ไม่ว่าง ไม่งั้นคืน null */
    public static String str(Object o) {
        if (!(o instanceof String)) return null;
        String t = (String) o;
        return t.isEmpty() ? null : t;
    }

    public static String str(Object o, String key) {
        return str(get(o, key));
    }

    public static boolean isNum(Object o) {
        return o instanceof Double;
    }

    public static double num(Object o, double def) {
        return o instanceof Double ? ((Double) o).doubleValue() : def;
    }

    public static boolean bool(Object o) {
        return Boolean.TRUE.equals(o);
    }

    /** ใส่เครื่องหมายคำพูดให้สตริง ใช้สร้าง body ของคำขอ */
    public static String quote(String t) {
        StringBuilder b = new StringBuilder(t.length() + 8).append('"');
        for (int k = 0; k < t.length(); k++) {
            char c = t.charAt(k);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        return b.append('"').toString();
    }
}
