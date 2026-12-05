package com.jomyutguide.walker.core;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * ตัวซิงก์เครื่องหมายเก็บแล้วของแอปกับบัญชีบนเว็บ (รุ่น 1.7.0 เจ้าของสั่ง 4 ธ.ค. 2026)
 * "คนที่ติ๊กค้างอยู่ตอนนี้ต้องไม่หาย" และ "ตอนติ๊กต้องเร็ว ไม่รู้สึกช้าหรือหน่วง"
 *
 * ไม่แตะ Android ทดสอบบนคอมได้ (CoreTest) กติกาอยู่ที่ TickSync ตัวนี้คือขั้นตอนการคุยกับเว็บ
 *
 * เธรด: ผู้ใช้ติ๊กบนเธรดหน้าจอ เรียก queue() ซึ่งแค่จดลงคิวในหน่วยความจำ ไม่แตะเครือข่าย
 *       run() ทำงานบนเธรดเบื้องหลังเท่านั้น ทุกครั้งที่ต้องแตะของในเครื่อง มันฝากงานกลับไปทำบนเธรดหน้าจอ (Host.onUi)
 *       การรับคำตอบของเว็บ (ลบคิว ตัดส่วนที่สวนทางกับที่ผู้ใช้เพิ่งกด แล้วแก้ของในเครื่อง) จึงเกิดเป็นก้อนเดียว
 *       ไม่มีจังหวะที่ผู้ใช้กดแทรกกลางแล้วถูกเขียนทับ
 */
public final class TickEngine {
    public static final int OK = 0;
    /** ต่อเว็บไม่ได้ หรือเว็บตอบผิดรูป ลองใหม่ทีหลัง ของในเครื่องกับคิวไม่ถูกแตะ */
    public static final int NET = 1;
    /** เว็บบอกว่าขอบ่อยเกินไป */
    public static final int RATE = 2;
    /** session ใช้ไม่ได้แล้ว หยุดจนกว่าจะล็อกอินใหม่ */
    public static final int AUTH = 3;
    /** บัญชีมีเครื่องหมายเกินเพดานของเว็บ */
    public static final int FULL = 4;
    /** แอปรุ่นนี้เก่าเกินที่เว็บรับ */
    public static final int OLD = 5;

    public interface Host {
        /** ทำงานนี้บนเธรดเดียวกับที่ผู้ใช้ติ๊ก แล้วรอจนเสร็จ */
        void onUi(Runnable r);

        /** ทุกคีย์ที่ติ๊กอยู่ในเครื่อง เป็นรูปคีย์ของเว็บ (ถูกเรียกบนเธรดของผู้ใช้) */
        Collection<String> localDone();

        /** เตรียมของที่ต้องใช้ตอนเอาคำตอบมาใช้ (ถูกเรียกบนเธรดเบื้องหลัง งานหนักทำตรงนี้) คืนอะไรก็ได้ ส่งต่อให้ apply */
        Object prepare(List<String> on, List<String> off);

        /** เอาการเปลี่ยนจากเว็บมาใช้กับของในเครื่อง (ถูกเรียกบนเธรดของผู้ใช้ ต้องเบา) */
        void apply(List<String> on, List<String> off, Object prepared);

        /** เก็บสถานะของตัวซิงก์ลงเครื่อง (ถูกเรียกบนเธรดของผู้ใช้) */
        void save(String user, long since, String pend);

        /** ส่งคำขอไปเว็บ (ถูกเรียกบนเธรดเบื้องหลัง) */
        Api.TickResult send(String body);
    }

    private final Host host;
    /** บัญชีที่เครื่องนี้ซิงก์ด้วยล่าสุด (null = ยังไม่เคย หรือสั่งให้รวมใหม่) */
    private String user;
    /** เลขรอบของเว็บที่เครื่องนี้รับมาแล้ว */
    private long since;
    private final LinkedHashMap<String, Boolean> pend;

    public TickEngine(Host host, String user, long since, String pend) {
        this.host = host;
        this.user = user == null || user.isEmpty() ? null : user;
        this.since = since < 0 ? 0 : since;
        this.pend = TickSync.split(pend);
    }

    public synchronized String user() {
        return user;
    }

    public synchronized long since() {
        return since;
    }

    public synchronized int pending() {
        return pend.size();
    }

    public synchronized String pendText() {
        return TickSync.join(pend);
    }

    /** จดการติ๊กลงคิว (คีย์รูปของเว็บ) เรียกบนเธรดของผู้ใช้ ไม่แตะเครือข่าย คืน false = คีย์นี้ซิงก์ไม่ได้ */
    public synchronized boolean queue(String serverKey, boolean on) {
        if (!TickSync.valid(serverKey)) return false;
        // ลบก่อนใส่ ให้คีย์ที่เพิ่งกดไปต่อท้ายคิว (ชุดที่กำลังส่งอยู่ไม่ถูกแซง)
        pend.remove(serverKey);
        pend.put(serverKey, on);
        return true;
    }

    /** ลืมว่าเคยซิงก์กับใคร รอบถัดไป = รวมของสองฝั่งใหม่ (ไม่มีอะไรถูกลบ) ทิ้งคิวด้วยถ้าสั่ง */
    public synchronized void forget(boolean dropQueue) {
        user = null;
        since = 0;
        if (dropQueue) pend.clear();
    }

    private void plan(final String account, final boolean serverWiped) {
        host.onUi(new Runnable() {
            public void run() {
                Collection<String> local = host.localDone();
                synchronized (TickEngine.this) {
                    TickSync.planFirst(pend, !serverWiped && account.equals(user), local);
                    user = account;
                    since = 0;
                    host.save(user, since, TickSync.join(pend));
                }
            }
        });
    }

    /**
     * ซิงก์หนึ่งรอบกับบัญชีนี้ ส่งคิวจนหมด (ทีละ TickSync.CHUNK) แล้วรับของที่เปลี่ยนบนเว็บ
     * เรียกบนเธรดเบื้องหลังเท่านั้น และทีละรอบ (ผู้เรียกกันไม่ให้ซ้อน)
     */
    public int run(final String account) {
        if (account == null || account.isEmpty()) return AUTH;
        String u;
        synchronized (this) {
            u = user;
        }
        if (!account.equals(u)) plan(account, false);
        for (int guard = 0; guard < 40; guard++) {
            final TickSync.Batch batch;
            final long s;
            synchronized (this) {
                batch = TickSync.take(pend, TickSync.CHUNK);
                s = since;
            }
            Api.TickResult r = host.send(TickSync.body(s, batch));
            if (r == null || r.status == 0) return NET;
            if (r.status == 401 || r.status == 403) return AUTH;
            if (r.status == 413) return FULL;
            if (r.status == 426) return OLD;
            if (r.status == 429) return RATE;
            if (r.status != 200) return NET;
            final TickSync.Delta d = TickSync.parse(r.body);
            if (d == null) return NET;
            if (d.rev < s) {
                // เว็บมีรอบน้อยกว่าที่เครื่องนี้จำไว้ = ข้อมูลฝั่งเว็บถูกล้างหรือย้อน ส่งของในเครื่องขึ้นใหม่ทั้งหมด ไม่ลบของตัวเอง
                plan(account, true);
                continue;
            }
            final Object prepared = host.prepare(d.on, d.off);
            final boolean[] more = new boolean[1];
            host.onUi(new Runnable() {
                public void run() {
                    synchronized (TickEngine.this) {
                        TickSync.ack(pend, batch);
                        TickSync.filter(d, pend);
                        since = d.rev;
                        more[0] = !pend.isEmpty();
                        if (!d.on.isEmpty() || !d.off.isEmpty()) host.apply(d.on, d.off, prepared);
                        host.save(user, since, TickSync.join(pend));
                    }
                }
            });
            if (!more[0]) return OK;
        }
        return OK;
    }
}
