package com.jomyutguide.walker.core;

import java.nio.charset.Charset;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * เซ็นคำขอที่ส่งไปประตูของแอปบนเว็บ (`/api/app/*`) เว็บรับเฉพาะคำขอที่ลายเซ็นถูก
 *
 * ลายเซ็น = HMAC-SHA256(กุญแจ, "v1 \n วิธี \n เส้นทาง \n เวลา \n เลขสุ่ม \n sha256(session)") เป็นฐานสิบหก
 * ต้องตรงกับตัวตรวจลายเซ็นฝั่งเว็บทุกตัวอักษร (`npm run app:check` เทียบกับโค้ดเว็บตัวจริง)
 *
 * ซอร์สนี้เปิดเผยได้: ความปลอดภัยอยู่ที่กุญแจ ซึ่งไม่อยู่ในซอร์ส (ใส่ตอน build และผูกกับลายเซ็นของไฟล์ APK)
 * เป้าหมายคือกันคนยิงคำขอเองจากเครื่องมืออื่น ไม่ได้อ้างว่ากันคนที่แกะแอปจนได้กุญแจ
 */
public final class Signer {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private Signer() {
    }

    public static String canonical(String method, String path, long ts, String nonce, String session) {
        return "v1\n" + method.toUpperCase(java.util.Locale.US) + "\n" + path + "\n" + ts + "\n" + nonce + "\n"
                + hex(sha256((session == null ? "" : session).getBytes(UTF8)));
    }

    public static String sign(byte[] key, String method, String path, long ts, String nonce, String session) {
        return hex(hmac(key, canonical(method, path, ts, nonce, session).getBytes(UTF8)));
    }

    /** เลขสุ่มใช้ครั้งเดียวต่อคำขอ 12 ไบต์ เป็นฐานสิบหก */
    public static String nonce() {
        byte[] b = new byte[12];
        RANDOM.nextBytes(b);
        return hex(b);
    }

    public static byte[] hmac(byte[] key, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String hex(byte[] b) {
        char[] out = new char[b.length * 2];
        for (int i = 0; i < b.length; i++) {
            out[i * 2] = HEX[(b[i] >> 4) & 15];
            out[i * 2 + 1] = HEX[b[i] & 15];
        }
        return new String(out);
    }
}
