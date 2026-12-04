package com.jomyutguide.walker.core;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * เรียงจุดให้เดินไล่เก็บต่อกันได้
 *
 * ถอดมาจาก `routeSort()` ในหน้าสำรวจของเว็บแบบบรรทัดต่อบรรทัด ผลต้องตรงกันทุกจุด
 * (ตัวตรวจ `npm run app:check` เทียบกับโค้ดเว็บตัวจริงทุกครั้ง) ถ้าเว็บแก้สูตร ต้องแก้ที่นี่ตาม
 *
 * ① ไล่หาจุดที่ใกล้สุดถัดไป เริ่มจากมุม x+y น้อยสุด
 * ② 2-opt แก้เส้นไขว้ ดูเฉพาะเพื่อนบ้าน K ตัวที่ใกล้สุด
 * ระยะ = เส้นตรง 3 มิติ บวกโทษเมื่อข้ามฉากย่อย (ถ้ำ ใต้น้ำ) เพื่อให้เข้าไปครั้งเดียวเก็บให้หมด
 */
public final class RouteSort {
    private static final int ROUTE_K = 10;
    private static final double SCENE_PENALTY = 200;

    private RouteSort() {
    }

    /** คืนลำดับเป็นดัชนีของรายการที่ส่งเข้ามา */
    public static int[] order(Pt[] list) {
        final int n = list.length;
        int[] ident = new int[n];
        for (int i = 0; i < n; i++) ident[i] = i;
        if (n < 3) return ident;

        final double[] X = new double[n];
        final double[] Y = new double[n];
        final double[] Z = new double[n];
        final boolean[] hasZ = new boolean[n];
        final int[] scene = new int[n];
        final String[] key = new String[n];
        Map<String, Integer> sceneId = new HashMap<String, Integer>();
        for (int i = 0; i < n; i++) {
            Pt p = list[i];
            X[i] = p.x;
            Y[i] = p.y;
            if (p.hasZ) { Z[i] = p.z; hasZ[i] = true; }
            String w = p.where == null ? "" : p.where;
            Integer id = sceneId.get(w);
            if (id == null) { id = sceneId.size(); sceneId.put(w, id); }
            scene[i] = id;
            key[i] = p.key;
        }

        // ① จุดเริ่ม = มุม x+y น้อยสุด
        int start = 0;
        for (int i = 1; i < n; i++) {
            double si = X[i] + Y[i];
            double sb = X[start] + Y[start];
            if (si < sb || (si == sb && key[i].compareTo(key[start]) < 0)) start = i;
        }
        boolean[] used = new boolean[n];
        int[] r = new int[n];
        r[0] = start;
        used[start] = true;
        for (int s = 1; s < n; s++) {
            int cur = r[s - 1];
            int ni = -1;
            double nd = Double.POSITIVE_INFINITY;
            for (int i = 0; i < n; i++) {
                if (used[i]) continue;
                double d = cost(X, Y, Z, hasZ, scene, cur, i);
                if (d < nd || (d == nd && key[i].compareTo(key[ni]) < 0)) { nd = d; ni = i; }
            }
            r[s] = ni;
            used[ni] = true;
        }

        // เพื่อนบ้าน K ตัวที่ใกล้สุดของแต่ละจุด เรียงใกล้ไปไกล
        final int K = Math.min(ROUTE_K, n - 1);
        int[] nb = new int[n * K];
        double[] nbd = new double[n * K];
        Arrays.fill(nb, -1);
        Arrays.fill(nbd, Double.POSITIVE_INFINITY);
        for (int a = 0; a < n; a++) {
            int o = a * K;
            int last = o + K - 1;
            for (int b = 0; b < n; b++) {
                if (a == b) continue;
                double d = cost(X, Y, Z, hasZ, scene, a, b);
                if (d > nbd[last] || (d == nbd[last] && nb[last] >= 0 && !(key[b].compareTo(key[nb[last]]) < 0))) continue;
                int j = last;
                while (j > o && (d < nbd[j - 1] || (d == nbd[j - 1] && key[b].compareTo(key[nb[j - 1]]) < 0))) {
                    nbd[j] = nbd[j - 1];
                    nb[j] = nb[j - 1];
                    j--;
                }
                nbd[j] = d;
                nb[j] = b;
            }
        }

        // ② 2-opt บนเส้นทางเปิด จุดเริ่มคงที่
        int[] pos = new int[n];
        for (int i = 0; i < n; i++) pos[r[i]] = i;
        boolean improved = true;
        for (int pass = 0; improved && pass < 50; pass++) {
            improved = false;
            for (int i = 0; i < n - 1; i++) {
                int a = r[i];
                double dab = i + 1 < n ? cost(X, Y, Z, hasZ, scene, r[i], r[i + 1]) : 0;
                for (int t = a * K, e = t + K; t < e; t++) {
                    int c = nb[t];
                    if (c < 0 || nbd[t] >= dab) break;
                    int k = pos[c];
                    int lo, hi;
                    if (k > i + 1) { lo = i; hi = k; } else if (k < i - 1) { lo = k; hi = i; } else continue;
                    double eLo = lo + 1 < n ? cost(X, Y, Z, hasZ, scene, r[lo], r[lo + 1]) : 0;
                    double eHi = hi + 1 < n ? cost(X, Y, Z, hasZ, scene, r[hi], r[hi + 1]) : 0;
                    double old = eLo + eHi;
                    double now = cost(X, Y, Z, hasZ, scene, r[lo], r[hi])
                            + (hi + 1 < n ? cost(X, Y, Z, hasZ, scene, r[lo + 1], r[hi + 1]) : 0);
                    if (now < old - 1e-9) {
                        for (int x = lo + 1, y = hi; x < y; x++, y--) {
                            int tmp = r[x];
                            r[x] = r[y];
                            r[y] = tmp;
                            pos[r[x]] = x;
                            pos[r[y]] = y;
                        }
                        improved = true;
                        break;
                    }
                }
            }
        }
        return r;
    }

    private static double cost(double[] X, double[] Y, double[] Z, boolean[] hasZ, int[] scene, int a, int b) {
        double dx = X[b] - X[a];
        double dy = Y[b] - Y[a];
        double dz = hasZ[a] && hasZ[b] ? Z[b] - Z[a] : 0;
        return Math.sqrt(dx * dx + dy * dy + dz * dz) + (scene[a] != scene[b] ? SCENE_PENALTY : 0);
    }
}
