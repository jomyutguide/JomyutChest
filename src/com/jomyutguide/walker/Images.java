package com.jomyutguide.walker;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import com.jomyutguide.walker.core.Api;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * โหลดภาพประกอบของจุด (ชุดเดียวกับหน้าต่างวิธีทำบนเว็บ) มาโชว์ในหน้าต่างรายละเอียด
 *
 * เบาเครื่อง: โหลดเฉพาะตอนผู้ใช้กด ? เปิดหน้าต่าง ทีละภาพบนเธรดเบื้องหลัง เก็บไฟล์ไว้ในแคชของแอป เปิดซ้ำไม่ต้องโหลดใหม่
 * ถอดภาพให้เล็กพอดีกับความกว้างที่โชว์ (ไม่ถือภาพเต็มขนาดในหน่วยความจำ) ไม่มีไลบรารีเพิ่ม
 * ปลอดภัย: โหลดจากเว็บของเราเท่านั้น และเฉพาะที่อยู่ใต้ /images/ (เป็นไฟล์สาธารณะของเว็บอยู่แล้ว ไม่เกี่ยวกับสิทธิ์ของจุด)
 */
final class Images {
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int MAX_BYTES = 4 << 20;
    /** จำนวนไฟล์ภาพที่เก็บไว้ในแคช เกินนี้ลบไฟล์ที่ไม่ได้เปิดนานสุดออก */
    private static final int KEEP = 60;
    private static final String UA = "JomyutGuideApp/1.0 (Android)";

    private Images() {
    }

    /** ที่อยู่ภาพที่ยอมโหลด: ใต้ /images/ ของเว็บเราเท่านั้น ไม่มีจุดสองจุดซ้อน ไม่มีส่วนค้นหา */
    static boolean allowed(String src) {
        return src != null && src.startsWith("/images/") && !src.contains("..") && src.indexOf('?') < 0 && src.indexOf('#') < 0
                && src.indexOf(' ') < 0 && src.indexOf('\\') < 0 && src.length() < 300;
    }

    /** โหลดแล้วใส่ลงช่องภาพ โหลดไม่ได้ = เรียก onFail (บนเธรดหลัก) ช่องภาพที่ถูกเอาไปใช้กับภาพอื่นแล้วจะไม่ถูกแตะ */
    static void load(final ImageView into, final String src, final int targetW, final Runnable onFail) {
        into.setTag(src);
        final Context app = into.getContext().getApplicationContext();
        POOL.execute(new Runnable() {
            public void run() {
                Bitmap b = null;
                try {
                    b = fetch(app, src, targetW);
                } catch (IOException e) {
                    // แจ้งผู้ใช้ข้างล่าง
                } catch (RuntimeException e) {
                    // ไฟล์ภาพเสีย
                } catch (OutOfMemoryError e) {
                    // เครื่องหน่วยความจำน้อย ไม่โชว์ภาพนี้
                }
                final Bitmap got = b;
                MAIN.post(new Runnable() {
                    public void run() {
                        if (!src.equals(into.getTag())) return;
                        if (got != null) into.setImageBitmap(got);
                        else if (onFail != null) onFail.run();
                    }
                });
            }
        });
    }

    private static Bitmap fetch(Context app, String src, int targetW) throws IOException {
        if (!allowed(src)) return null;
        File dir = new File(app.getCacheDir(), "img");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("สร้างโฟลเดอร์แคชภาพไม่ได้");
        File f = new File(dir, name(src));
        if (f.isFile() && f.length() > 0) {
            f.setLastModified(System.currentTimeMillis());
        } else {
            download(src, f);
            prune(dir);
        }
        Bitmap b = decode(f, targetW);
        if (b == null) f.delete(); // ไฟล์เสีย รอบหน้าโหลดใหม่
        return b;
    }

    private static String name(String src) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(src.getBytes("UTF-8"));
            StringBuilder b = new StringBuilder(40);
            for (byte x : d) b.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
            return b.toString();
        } catch (NoSuchAlgorithmException e) {
            return "h" + Integer.toHexString(src.hashCode()) + "_" + src.length();
        } catch (IOException e) {
            return "h" + Integer.toHexString(src.hashCode()) + "_" + src.length();
        }
    }

    private static void download(String src, File dst) throws IOException {
        HttpURLConnection c = null;
        File tmp = new File(dst.getPath() + ".tmp");
        try {
            c = (HttpURLConnection) new URL(Api.LIVE + src).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(25000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept", "image/webp,image/*");
            if (c.getResponseCode() != 200) throw new IOException("เว็บตอบ " + c.getResponseCode());
            String type = c.getContentType();
            if (type == null || !type.startsWith("image/")) throw new IOException("ไม่ใช่ไฟล์ภาพ");
            InputStream in = c.getInputStream();
            FileOutputStream o = new FileOutputStream(tmp);
            try {
                byte[] buf = new byte[1 << 14];
                int n, total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_BYTES) throw new IOException("ไฟล์ภาพใหญ่เกินไป");
                    o.write(buf, 0, n);
                }
            } finally {
                o.close();
                in.close();
            }
            if (dst.exists()) dst.delete();
            if (!tmp.renameTo(dst)) throw new IOException("บันทึกภาพลงเครื่องไม่ได้");
        } finally {
            if (tmp.exists()) tmp.delete();
            if (c != null) c.disconnect();
        }
    }

    /** ถอดภาพให้กว้างใกล้เคียงกับที่จะโชว์ (ย่อทีละครึ่ง ไม่ให้เล็กกว่าที่โชว์) */
    private static Bitmap decode(File f, int targetW) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        int sample = 1;
        while (targetW > 0 && o.outWidth / (sample * 2) >= targetW) sample *= 2;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = sample;
        return BitmapFactory.decodeFile(f.getPath(), d);
    }

    private static void prune(File dir) {
        File[] fs = dir.listFiles();
        if (fs == null || fs.length <= KEEP) return;
        Arrays.sort(fs, new Comparator<File>() {
            public int compare(File a, File b) {
                long d = a.lastModified() - b.lastModified();
                return d < 0 ? -1 : d > 0 ? 1 : 0;
            }
        });
        for (int i = 0; i < fs.length - KEEP; i++) fs[i].delete();
    }
}
