package cl.saltosensor;

import java.util.ArrayList;
import java.util.List;

/**
 * Encoder de barra con el acelerómetro del teléfono fijado a la barra.
 * 1) Calibra la dirección de la gravedad con el primer tramo quieto.
 * 2) Proyecta la aceleración sobre la vertical y resta g.
 * 3) Integra a velocidad y corrige la deriva poniendo v = 0 en cada tramo quieto
 *    (corrección lineal entre tramos quietos consecutivos).
 * 4) Cada fase concéntrica (v > 0 sostenida) es una repetición.
 * No depende de Android, para poder probarla fuera del teléfono.
 */
public final class BarEncoder {

    public static final double G = 9.80665;

    private BarEncoder() {}

    public static final class Rep {
        public int number;
        public double start, end;        // s
        public double meanVel;           // velocidad media concéntrica (m/s)
        public double peakVel;           // m/s
        public double rom;               // desplazamiento concéntrico (m)
        public double lossPct;           // % respecto de la mejor repetición
    }

    public static final class Result {
        public final double[] tS;
        public final double[] vel;
        public final List<Rep> reps;
        public final double bestMeanVel;
        public final double setLossPct;   // (mejor - última) / mejor
        public final boolean calibrated;

        Result(double[] tS, double[] vel, List<Rep> reps, double best, double loss, boolean calibrated) {
            this.tS = tS;
            this.vel = vel;
            this.reps = reps;
            this.bestMeanVel = best;
            this.setLossPct = loss;
            this.calibrated = calibrated;
        }
    }

    public static Result analyze(long[] tNs, float[] ax, float[] ay, float[] az, int n) {
        double[] t = new double[n];
        for (int i = 0; i < n; i++) t[i] = (tNs[i] - tNs[0]) / 1e9;
        if (n < 20) return new Result(t, new double[n], new ArrayList<Rep>(), 0, 0, false);

        // 1) gravedad: promedio de los primeros 0,5 s (el usuario está quieto con la barra)
        double gx = 0, gy = 0, gz = 0;
        int k = 0;
        while (k < n && t[k] <= 0.5) { gx += ax[k]; gy += ay[k]; gz += az[k]; k++; }
        if (k < 5) return new Result(t, new double[n], new ArrayList<Rep>(), 0, 0, false);
        gx /= k; gy /= k; gz /= k;
        double gm = Math.sqrt(gx * gx + gy * gy + gz * gz);
        boolean calibrated = Math.abs(gm - G) < 1.5;
        double ux = gx / gm, uy = gy / gm, uz = gz / gm;

        // 2) aceleración vertical (hacia arriba positiva), restando la gravedad medida
        double[] a = new double[n];
        for (int i = 0; i < n; i++) a[i] = ax[i] * ux + ay[i] * uy + az[i] * uz - gm;

        // suavizado leve (media móvil ~20 ms)
        double hz = (n - 1) / (t[n - 1] - t[0]);
        int w = Math.max(1, (int) Math.round(hz * 0.02));
        double[] as = movingAverage(a, w);

        // 3) tramos quietos: |a| medio bajo en una ventana de 0,4 s (pausa entre repeticiones)
        boolean[] still = new boolean[n];
        int win = Math.max(5, (int) Math.round(hz * 0.4));
        double[] absA = new double[n];
        for (int i = 0; i < n; i++) absA[i] = Math.abs(as[i]);
        double[] meanAbs = movingAverage(absA, win);
        for (int i = 0; i < n; i++) still[i] = meanAbs[i] < 0.30;

        double[] v = new double[n];
        for (int i = 1; i < n; i++) {
            v[i] = still[i] ? 0 : v[i - 1] + 0.5 * (as[i] + as[i - 1]) * (t[i] - t[i - 1]);
        }
        // corrección de deriva: dentro de cada tramo en movimiento, restar la recta
        // que lleva la velocidad final a 0 (el tramo empieza en 0 por ZUPT)
        int i = 0;
        while (i < n) {
            if (!still[i]) {
                int s = i;
                while (i < n && !still[i]) i++;
                int e = i - 1;
                if (i < n) { // terminó en un tramo quieto: sabemos que v debía llegar a 0
                    double drift = v[e] + 0.5 * as[e] * (t[Math.min(e + 1, n - 1)] - t[e]);
                    double span = t[e] - t[s] + 1e-9;
                    for (int j = s; j <= e; j++) v[j] -= drift * (t[j] - t[s]) / span;
                }
            } else {
                i++;
            }
        }

        // 4) repeticiones: fases con v > 0,05 m/s, duración > 0,15 s y ROM > 0,08 m
        List<Rep> reps = new ArrayList<>();
        i = 1;
        while (i < n) {
            if (v[i] > 0.05) {
                int s0 = i;
                while (s0 > 0 && v[s0 - 1] > 0) s0--;
                int e0 = i;
                while (e0 < n - 1 && v[e0 + 1] > 0) e0++;
                double pk = 0;
                for (int j = s0; j <= e0; j++) pk = Math.max(pk, v[j]);
                // límites de la fase concéntrica: v sobre el 4 % del pico (evita colas de deriva)
                double thrB = Math.max(0.03, 0.04 * pk);
                int s = s0, e = e0;
                while (s < e0 && v[s] < thrB) s++;
                while (e > s && v[e] < thrB) e--;
                double dur = t[e] - t[s];
                double disp = 0, peak = 0;
                for (int j = s + 1; j <= e; j++) {
                    disp += 0.5 * (v[j] + v[j - 1]) * (t[j] - t[j - 1]);
                    peak = Math.max(peak, v[j]);
                }
                if (dur > 0.15 && disp > 0.08) {
                    Rep r = new Rep();
                    r.start = t[s];
                    r.end = t[e];
                    r.rom = disp;
                    r.peakVel = peak;
                    r.meanVel = disp / dur;
                    reps.add(r);
                }
                i = e0 + 1;
            } else {
                i++;
            }
        }
        double best = 0;
        for (Rep r : reps) best = Math.max(best, r.meanVel);
        for (int j = 0; j < reps.size(); j++) {
            Rep r = reps.get(j);
            r.number = j + 1;
            r.lossPct = best > 0 ? (best - r.meanVel) / best * 100 : 0;
        }
        double loss = reps.isEmpty() ? 0 : reps.get(reps.size() - 1).lossPct;
        return new Result(t, v, reps, best, loss, calibrated);
    }

    private static double[] movingAverage(double[] x, int w) {
        int n = x.length;
        double[] out = new double[n];
        int half = w / 2;
        // ventana centrada
        double[] cs = new double[n + 1];
        for (int i = 0; i < n; i++) cs[i + 1] = cs[i] + x[i];
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - half), b = Math.min(n - 1, i + half);
            out[i] = (cs[b + 1] - cs[a]) / (b - a + 1);
        }
        return out;
    }
}
