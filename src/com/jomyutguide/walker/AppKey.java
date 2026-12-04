package com.jomyutguide.walker;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;

import com.jomyutguide.walker.core.Signer;

/**
 * กุญแจเซ็นคำขอของแอปตัวนี้ = HMAC(ค่าลับที่ใส่ตอน build, ลายนิ้วมือของใบรับรองที่เซ็นไฟล์ APK นี้)
 *
 * · ค่าลับไม่อยู่ในซอร์ส: `BuildSecret` ถูกสร้างตอน build จากไฟล์ใน `App/keystore/` (ไม่เข้า git)
 *   คน build เองจากซอร์สจะได้ค่าลับสุ่มของตัวเอง ซึ่งเว็บไม่รู้จัก
 * · ผูกกับใบรับรองที่เซ็น APK: เอาแอปของเราไปแก้แล้วเซ็นใหม่ ลายนิ้วมือเปลี่ยน กุญแจที่คำนวณได้ก็เปลี่ยน เว็บไม่รับ
 * นี่คือการกันคนยิงคำขอจากเครื่องมืออื่น (ระดับที่เจ้าของสั่ง) ไม่ใช่การกันคนที่ตั้งใจแกะแอป
 */
final class AppKey {
    private AppKey() {
    }

    /** คืน null ถ้าอ่านใบรับรองของตัวเองไม่ได้ (แอปจะใช้ทางสำรองของเว็บแทน) */
    @SuppressWarnings("deprecation")
    static byte[] derive(Context c) {
        try {
            PackageManager pm = c.getPackageManager();
            Signature[] sigs;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo pi = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                sigs = pi.signingInfo == null ? null : pi.signingInfo.getApkContentsSigners();
            } else {
                sigs = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNATURES).signatures;
            }
            if (sigs == null || sigs.length == 0) return null;
            byte[] cert = Signer.sha256(sigs[0].toByteArray());
            return Signer.hmac(BuildSecret.get(), cert);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
