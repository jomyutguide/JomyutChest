package com.jomyutguide.walker.core;

/** จุดหนึ่งจุดบนเส้นทางเดินเก็บ */
public final class Pt {
    public static final byte CHEST = 0;
    public static final byte PUZZLE = 1;
    public static final byte MONSTER = 2;
    /** จุดเก็บของสะสมประจำแมพ (โหมดที่สองของแอป) ไม่อยู่ในตัวกรองชนิดของโหมดจุดปริศนา */
    public static final byte COLLECT = 3;

    /** คีย์ประจำจุด ไม่ขึ้นกับลำดับ ใช้จำว่าเก็บแล้ว (`gp-<เลข>` · id ของจุดที่ทำมือ · `col-<เลข>` ของสะสม) */
    public String key;
    public byte cat;
    public int x;
    public int y;
    public int z;
    /** บางจุดไม่มีความสูง (0 เป็นค่าจริง จึงต้องมีธงแยก) */
    public boolean hasZ;
    /** ฉากย่อยที่จุดนี้อยู่ เช่น ถ้ำ ใต้น้ำ (ไม่มี = แผนที่หลัก) */
    public String where;
    /** ชื่อจุด ถ้ามี */
    public String title;
    /** วิธีทำ ถ้ามี (หลายบรรทัด) */
    public String body;
    /**
     * ภาพประกอบของจุดนี้ (ชุดเดียวกับหน้าต่างวิธีทำบนเว็บ) บรรทัดละภาพ: `ที่อยู่ภาพ\tกว้าง\tสูง\tคำบรรยาย`
     * ที่อยู่ภาพขึ้นต้นด้วย /images/ เสมอ (ตัวแปลงทิ้งอย่างอื่น) แอปโหลดจากเว็บตอนเปิดหน้าต่างรายละเอียดเท่านั้น
     */
    public String imgs;
    /**
     * จุดนี้มีรายละเอียดให้อ่านเพิ่ม (วิธีทำ เงื่อนไข ต้องทำอะไรก่อน หรือมีภาพประกอบ) = ขึ้นเครื่องหมาย ? ให้กดอ่าน
     * เจ้าของสั่ง 4 ธ.ค. 2026: "กล่องไหนที่เป็นเควสต่อเรื่อง เช่นต้องไปเก็บกล่องอื่นก่อน ให้ทำเครื่องหมาย ?"
     * ของสะสม: ย่านของชิ้น (เช่น บนหลังคา) มีทุกชิ้น ไม่นับ นับเฉพาะชิ้นที่มีหมายเหตุ ไม่งั้น ? ขึ้นทุกชิ้นจนไม่มีความหมาย
     */
    public boolean more;

    public static String catName(byte cat) {
        if (cat == CHEST) return L.t("หีบ", "Chest", "宝箱");
        if (cat == PUZZLE) return L.t("ปริศนา", "Puzzle", "谜题");
        if (cat == COLLECT) return L.t("ของสะสม", "Collectible", "收集品");
        return L.t("มอนสเตอร์", "Monster", "怪物");
    }
}
