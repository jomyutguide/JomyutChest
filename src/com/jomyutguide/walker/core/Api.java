package com.jomyutguide.walker.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.zip.GZIPInputStream;

/**
 * ตัวคุยกับเว็บ ใช้ API ชุดเดียวกับหน้าเว็บ ไม่มี endpoint พิเศษของแอป
 *
 * 🔒 สิทธิ์ทั้งหมดตัดสินที่เซิร์ฟเวอร์ แอปแค่ส่งคุกกี้ session ไปด้วย แล้วใช้ของที่ได้กลับมา
 * รหัสผ่านไม่ถูกเก็บลงเครื่อง เก็บเฉพาะค่า session ที่เซิร์ฟเวอร์ออกให้
 */
public final class Api {
    public static final String LIVE = "https://jomyutguide.com";
    private static final String UA = "JomyutGuideApp/1.0 (Android)";
    private static final String SESSION_COOKIE = "jmg_sess";
    private static final String CHALLENGE_COOKIE = "jmg_2fa";
    private static final Charset UTF8 = Charset.forName("UTF-8");

    private final String base;
    /** ค่า session ปัจจุบัน (null = ยังไม่ล็อกอิน) ผู้เรียกเป็นคนเก็บลงเครื่อง */
    public String session;
    /** ใบท้าทายระหว่างรอรหัส 6 หลัก อยู่ในหน่วยความจำเท่านั้น */
    private String challenge;
    /** กุญแจเซ็นคำขอของแอปตัวนี้ (null = ไม่มี ใช้ทางสำรองของเว็บ) ผู้เรียกเป็นคนใส่ ไม่ได้อยู่ในซอร์ส */
    public byte[] appKey;
    /** เลขรุ่นของแอป ส่งไปกับคำขอ เซิร์ฟเวอร์ใช้ตัดรุ่นเก่าออกได้ */
    public int appVersion;
    /** ส่วนต่างเวลาเซิร์ฟเวอร์กับเครื่อง (มิลลิวินาที) ปรับเองเมื่อเซิร์ฟเวอร์บอกว่าเวลาไม่ตรง (เปิดให้ตัวทดสอบตั้งค่าได้) */
    public long clockOffset;

    public Api(String base) {
        this.base = base;
    }

    public static final class LoginResult {
        public static final int OK = 0;
        /** ต้องกรอกรหัส 6 หลักจากแอปยืนยันตัวตนต่อ */
        public static final int NEED_CODE = 1;
        /** บัญชีนี้ต้องตั้งค่ายืนยัน 2 ชั้นบนเว็บก่อน */
        public static final int NEED_SETUP = 2;
        public static final int FAIL = 3;
        public int state = FAIL;
        public String message;
        public String username;
        public String role;
    }

    public static final class Me {
        /** null = ไม่ได้ล็อกอิน หรือ session หมดอายุ */
        public String username;
        public String role;
    }

    /** คำตอบของการซิงก์เครื่องหมายเก็บแล้ว */
    public static final class TickResult {
        /** รหัสคำตอบของเว็บ (0 = ต่อเว็บไม่ได้) */
        public int status;
        public String body;
    }

    private static final class Resp {
        int status;
        String body;
        /** คำตอบมาจากประตูของแอปจริง (มีหัวข้อ x-jmg-app) */
        boolean appDoor;
        /** เวลาของเซิร์ฟเวอร์ที่ประตูของแอปบอกมา (0 = ไม่ได้บอก) */
        long serverTime;
    }

    public LoginResult login(String username, String password) {
        challenge = null;
        String body = "{\"username\":" + MiniJson.quote(username) + ",\"password\":" + MiniJson.quote(password) + "}";
        return finishLogin(call("POST", "/api/auth/login", body, null, null));
    }

    public LoginResult verify(String code) {
        if (challenge == null) {
            LoginResult r = new LoginResult();
            r.message = L.t("หมดเวลายืนยันตัวตน กรุณาเข้าสู่ระบบใหม่", "Verification timed out, please sign in again", "验证超时，请重新登录");
            return r;
        }
        String body = "{\"code\":" + MiniJson.quote(code) + "}";
        return finishLogin(call("POST", "/api/auth/totp/verify", body, CHALLENGE_COOKIE + "=" + challenge, null));
    }

    private LoginResult finishLogin(Resp rp) {
        LoginResult r = new LoginResult();
        if (rp == null) {
            r.message = L.t("ต่อเว็บไม่ได้ เช็กอินเทอร์เน็ตแล้วลองใหม่", "Cannot reach the website, check your internet and try again", "无法连接网站，请检查网络后重试");
            return r;
        }
        Object j = safeParse(rp.body);
        if (rp.status != 200) {
            r.message = errorText(j, rp.status);
            return r;
        }
        r.username = MiniJson.str(j, "username");
        r.role = MiniJson.str(j, "role");
        if (MiniJson.bool(MiniJson.get(j, "ok"))) {
            if (session == null) {
                r.message = L.t("เว็บไม่ได้ส่ง session กลับมา ลองใหม่อีกครั้ง", "The website did not return a session, try again", "网站未返回会话，请重试");
                return r;
            }
            challenge = null;
            r.state = LoginResult.OK;
            return r;
        }
        String two = MiniJson.str(j, "twoFactor");
        if ("verify".equals(two) && challenge != null) {
            r.state = LoginResult.NEED_CODE;
        } else if ("setup".equals(two)) {
            challenge = null;
            r.state = LoginResult.NEED_SETUP;
            r.message = L.t("บัญชีนี้ต้องตั้งค่ายืนยันตัวตน 2 ชั้นบนเว็บก่อน แล้วค่อยกลับมาล็อกอินในแอป", "This account must set up two-step verification on the website first, then sign in here", "此账号需先在网站设置两步验证，再回到应用登录");
        } else {
            r.message = L.t("เข้าสู่ระบบไม่สำเร็จ", "Login failed", "登录失败");
        }
        return r;
    }

    /** ถามเว็บว่า session นี้ยังใช้ได้ไหม และตอนนี้เป็นระดับไหน */
    public Me me() throws IOException {
        Resp rp = call("GET", "/api/auth/me", null, sessionCookie(), null);
        if (rp == null || rp.status != 200) throw new IOException(L.t("ต่อเว็บไม่ได้", "Cannot reach the website", "无法连接网站"));
        Object user = MiniJson.get(safeParse(rp.body), "user");
        Me m = new Me();
        m.username = MiniJson.str(user, "username");
        m.role = MiniJson.str(user, "role");
        return m;
    }

    /**
     * ข้อมูลเมืองตามสิทธิ์ของ session นี้ (ตัวหนังสือ JSON ดิบ)
     *
     * ทางหลัก = ประตูของแอป `/api/app/city/<เมือง>` ที่ต้องเซ็นคำขอ (ก้อนเล็กกว่า มีเฉพาะจุดสำรวจ)
     * ทางสำรอง = `/api/city/<เมือง>` ของเว็บ ใช้เฉพาะเมื่อแอปนี้ไม่มีกุญแจ หรือเว็บยังไม่มีประตูของแอป
     * (คำตอบไม่มีหัวข้อ x-jmg-app = เส้นทางนั้นยังไม่ถูก deploy) สิทธิ์ตัดสินที่เซิร์ฟเวอร์ทั้งสองทาง
     */
    public String city(String id) throws IOException {
        return city(id, L.TH);
    }

    /**
     * lang = ภาษาของข้อความที่ขอ (เว็บแปลให้หลังตัดสิทธิ์แล้ว ด้วย `?lang=en` หรือ `?lang=zh` ไทยไม่ต้องใส่)
     * ลายเซ็นของประตูแอปคิดจากเส้นทางล้วน ไม่รวมส่วนหลังเครื่องหมายคำถาม (ตรงกับ requireApp ของเว็บ)
     */
    public String city(String id, int lang) throws IOException {
        String q = lang == L.EN ? "?lang=en" : lang == L.ZH ? "?lang=zh" : "";
        if (appKey != null && appKey.length > 0) {
            String path = "/api/app/city/" + id;
            Resp rp = signed(path, q);
            if (rp == null) throw new IOException(L.t("ต่อเว็บไม่ได้", "Cannot reach the website", "无法连接网站"));
            // 503 = เว็บมีประตูของแอปแล้วแต่ยังไม่ได้ตั้งกุญแจ (ปิดไว้) ให้ใช้ทางของเว็บไปก่อน แอปจะไม่ค้างเพราะลำดับการ deploy
            if (rp.appDoor && rp.status != 503) {
                if (rp.status == 401 && rp.serverTime > 0) {
                    // นาฬิกาของเครื่องอาจเพี้ยน ปรับตามเวลาของเซิร์ฟเวอร์แล้วลองอีกครั้งเดียว
                    clockOffset = rp.serverTime - System.currentTimeMillis();
                    rp = signed(path, q);
                    if (rp == null) throw new IOException(L.t("ต่อเว็บไม่ได้", "Cannot reach the website", "无法连接网站"));
                }
                if (rp.status == 200) return rp.body;
                throw new IOException(errorText(safeParse(rp.body), rp.status));
            }
        }
        Resp rp = call("GET", "/api/city/" + id + q, null, sessionCookie(), null);
        if (rp == null) throw new IOException(L.t("ต่อเว็บไม่ได้", "Cannot reach the website", "无法连接网站"));
        if (rp.status != 200) throw new IOException(L.t("เว็บตอบ ", "Website replied ", "网站返回 ") + rp.status);
        return rp.body;
    }

    private Resp signed(String path, String query) {
        return signed("GET", path, query, null);
    }

    private Resp signed(String method, String path, String query, String jsonBody) {
        long ts = System.currentTimeMillis() + clockOffset;
        String nonce = Signer.nonce();
        String sig = Signer.sign(appKey, method, path, ts, nonce, session);
        return call(method, path + query, jsonBody, sessionCookie(), new String[] {
            "x-jmg-app", String.valueOf(appVersion), "x-jmg-ts", String.valueOf(ts), "x-jmg-nonce", nonce, "x-jmg-sig", sig,
        });
    }

    /**
     * ซิงก์เครื่องหมายเก็บแล้วกับบัญชี (ต้องล็อกอิน) ส่ง { since, on, off } รับ { rev, full, on, off } กติกาอยู่ที่ TickSync
     *
     * ทางหลัก = ประตูของแอป `/api/app/ticks` ที่ต้องเซ็นคำขอ ทางสำรอง = `/api/ticks` ของหน้าเว็บ (เหตุผลเดียวกับ city())
     * ส่งเฉพาะรหัสของจุดที่ติ๊ก ไม่มีพิกัด ไม่มีข้อมูลของเครื่อง · ส่งซ้ำได้ไม่มีผลข้างเคียง (เว็บรับค่าเดิมซ้ำแล้วไม่ถือว่าเปลี่ยน)
     */
    public TickResult ticks(String jsonBody) {
        TickResult out = new TickResult();
        Resp rp;
        if (appKey != null && appKey.length > 0) {
            String path = "/api/app/ticks";
            rp = signed("POST", path, "", jsonBody);
            if (rp == null) return out;
            if (rp.appDoor && rp.status != 503) {
                if (rp.status == 401 && rp.serverTime > 0 && Math.abs(rp.serverTime - (System.currentTimeMillis() + clockOffset)) > 60000) {
                    // นาฬิกาของเครื่องเพี้ยน ปรับตามเวลาของเซิร์ฟเวอร์แล้วลองอีกครั้งเดียว
                    clockOffset = rp.serverTime - System.currentTimeMillis();
                    rp = signed("POST", path, "", jsonBody);
                    if (rp == null) return out;
                }
                out.status = rp.status;
                out.body = rp.body;
                return out;
            }
        }
        rp = call("POST", "/api/ticks", jsonBody, sessionCookie(), null);
        if (rp == null) return out;
        out.status = rp.status;
        out.body = rp.body;
        return out;
    }

    public void logout() {
        if (session != null) call("POST", "/api/auth/logout", "{}", sessionCookie(), null);
        session = null;
        challenge = null;
    }

    private String sessionCookie() {
        return session == null ? null : SESSION_COOKIE + "=" + session;
    }

    private static Object safeParse(String s) {
        try {
            return s == null || s.isEmpty() ? null : MiniJson.parse(s);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String errorText(Object j, int status) {
        String a = MiniJson.str(j, "statusMessage");
        String b = MiniJson.str(j, "message");
        // ข้อความจากเว็บเป็นภาษาไทย ใช้ตรง ๆ ได้เฉพาะตอนแอปเป็นภาษาไทย ภาษาอื่นบอกตามรหัสของคำตอบ
        if (L.get() == L.TH) {
            if (a != null && hasThai(a)) return a;
            if (b != null && hasThai(b)) return b;
        } else {
            if (status == 401) return L.t("", "Sign-in failed or this request was refused", "登录失败或请求被拒绝");
            if (status == 404) return L.t("", "Not found", "未找到");
            if (status == 426) return L.t("", "This app version is too old, please update", "应用版本过旧，请更新");
        }
        if (status == 429) return L.t("ลองบ่อยเกินไป รอสักครู่แล้วลองใหม่", "Too many attempts, wait a moment and try again", "请求过于频繁，请稍后再试");
        return L.t("เว็บตอบกลับผิดปกติ", "Unexpected reply from the website", "网站返回异常") + " (" + status + ")";
    }

    private static boolean hasThai(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0E00 && c <= 0x0E7F) return true;
        }
        return false;
    }

    /** คืน null เมื่อเครือข่ายมีปัญหา · headers = คู่ ชื่อ ค่า เรียงกัน (หรือ null) */
    private Resp call(String method, String path, String jsonBody, String cookie, String[] headers) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(base + path).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(10000);
            c.setReadTimeout(25000);
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("Accept-Encoding", "gzip");
            if (cookie != null) c.setRequestProperty("Cookie", cookie);
            if (headers != null) {
                for (int i = 0; i + 1 < headers.length; i += 2) c.setRequestProperty(headers[i], headers[i + 1]);
            }
            if (jsonBody != null) {
                byte[] b = jsonBody.getBytes(UTF8);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                // ไม่ใช้โหมด streaming: บน JVM โหมดนั้นทำให้อ่านเนื้อหาของคำตอบ 401 ไม่ได้ ข้อความจากเว็บเลยหาย
                OutputStream o = c.getOutputStream();
                o.write(b);
                o.close();
            }
            Resp r = new Resp();
            r.status = c.getResponseCode();
            readCookies(c);
            r.appDoor = c.getHeaderField("x-jmg-app") != null;
            String st = c.getHeaderField("x-jmg-time");
            if (st != null) {
                try {
                    r.serverTime = Long.parseLong(st.trim());
                } catch (NumberFormatException e) {
                    r.serverTime = 0;
                }
            }
            InputStream in = r.status >= 400 ? c.getErrorStream() : c.getInputStream();
            if (in != null) {
                if ("gzip".equalsIgnoreCase(c.getContentEncoding())) in = new GZIPInputStream(in);
                ByteArrayOutputStream bo = new ByteArrayOutputStream(1 << 16);
                byte[] buf = new byte[1 << 14];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close();
                r.body = new String(bo.toByteArray(), UTF8);
            }
            return r;
        } catch (IOException e) {
            return null;
        } catch (RuntimeException e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void readCookies(HttpURLConnection c) {
        for (int i = 0; ; i++) {
            String k = c.getHeaderFieldKey(i);
            String v = c.getHeaderField(i);
            if (k == null && v == null) break;
            if (k == null || !k.equalsIgnoreCase("Set-Cookie") || v == null) continue;
            int semi = v.indexOf(';');
            String pair = semi < 0 ? v : v.substring(0, semi);
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String name = pair.substring(0, eq).trim();
            String val = pair.substring(eq + 1).trim();
            if (name.equals(SESSION_COOKIE)) session = val.isEmpty() ? null : val;
            else if (name.equals(CHALLENGE_COOKIE)) challenge = val.isEmpty() ? null : val;
        }
    }
}
