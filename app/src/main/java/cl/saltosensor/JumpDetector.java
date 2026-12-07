package cl.saltosensor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Detección de la fase de vuelo a partir de la magnitud de la aceleración
 * (sensor TYPE_ACCELEROMETER, incluye la gravedad). Durante el vuelo el
 * acelerómetro marca cerca de 0 (caída libre); el despegue y el aterrizaje
 * se toman como los cruces del umbral, interpolados entre muestras.
 * Altura por tiempo de vuelo (Bosco): h = g * t^2 / 8.
 * No depende de Android, para poder probarla fuera del teléfono.
 */
public final class JumpDetector {

    public static final double G = 9.80665;
    public static final double DEFAULT_THRESHOLD = 0.4 * G;
    public static final double MIN_FLIGHT_S = 0.12;
    public static final double MAX_FLIGHT_S = 1.00;

    private JumpDetector() {}

    public static final class Flight {
        public final double takeoff;   // s desde el inicio del registro
        public final double landing;   // s desde el inicio del registro
        public final int startIndex;
        public final int endIndex;

        Flight(double takeoff, double landing, int startIndex, int endIndex) {
            this.takeoff = takeoff;
            this.landing = landing;
            this.startIndex = startIndex;
            this.endIndex = endIndex;
        }

        public double flightTime() { return landing - takeoff; }

        public double heightCm() {
            double t = flightTime();
            return G * t * t / 8.0 * 100.0;
        }
    }

    public static final class RsiResult {
        public final List<Flight> flights;
        public final double[] contactS;   // contacto previo a cada salto (desde el 2.º)
        public final double[] heightCm;
        public final double[] rsi;        // altura (m) / contacto (s)
        public final double best5Rsi;
        public final double best5HeightCm;
        public final double best5ContactS;

        RsiResult(List<Flight> flights, double[] contactS, double[] heightCm, double[] rsi,
                  double best5Rsi, double best5HeightCm, double best5ContactS) {
            this.flights = flights;
            this.contactS = contactS;
            this.heightCm = heightCm;
            this.rsi = rsi;
            this.best5Rsi = best5Rsi;
            this.best5HeightCm = best5HeightCm;
            this.best5ContactS = best5ContactS;
        }

        public int validJumps() { return rsi.length; }
    }

    /** Frecuencia de muestreo real (Hz) a partir de los timestamps en nanosegundos. */
    public static double samplingHz(long[] tNs, int n) {
        if (n < 2) return 0;
        double span = (tNs[n - 1] - tNs[0]) / 1e9;
        return span > 0 ? (n - 1) / span : 0;
    }

    public static List<Flight> findFlights(long[] tNs, float[] mag, int n) {
        return findFlights(tNs, mag, n, DEFAULT_THRESHOLD, MIN_FLIGHT_S, MAX_FLIGHT_S);
    }

    public static List<Flight> findFlights(long[] tNs, float[] mag, int n,
                                           double thr, double minFlight, double maxFlight) {
        List<Flight> out = new ArrayList<>();
        if (n < 3) return out;
        long t0 = tNs[0];
        int i = 1;
        while (i < n) {
            if (mag[i] < thr && mag[i - 1] >= thr) {
                int start = i;
                double takeoff = cross(tNs, mag, i - 1, i, thr, t0);
                int j = i + 1;
                int end = -1;
                while (j < n) {
                    if (mag[j] >= thr) {
                        boolean impact = mag[j] > 1.2 * G;
                        boolean sustained = (j + 1 >= n) || mag[j + 1] >= thr;
                        if (impact || sustained) { end = j; break; }
                    }
                    j++;
                }
                if (end < 0) break; // el registro terminó en el aire
                int lastBelow = end - 1;
                double landing = cross(tNs, mag, lastBelow, end, thr, t0);
                double ft = landing - takeoff;
                if (ft >= minFlight && ft <= maxFlight) {
                    out.add(new Flight(takeoff, landing, start, lastBelow));
                }
                i = end + 1;
            } else {
                i++;
            }
        }
        return out;
    }

    /** Salto único (CMJ, SJ, Abalakov): el vuelo más largo del registro. */
    public static Flight bestJump(List<Flight> flights) {
        Flight best = null;
        for (Flight f : flights) {
            if (best == null || f.flightTime() > best.flightTime()) best = f;
        }
        return best;
    }

    /** Test 10/5: RSI de cada salto con su contacto previo; promedio de los 5 mejores. */
    public static RsiResult rsi(List<Flight> flights) {
        List<double[]> rows = new ArrayList<>();
        for (int k = 1; k < flights.size(); k++) {
            double contact = flights.get(k).takeoff - flights.get(k - 1).landing;
            if (contact > 0.05 && contact < 0.80) {
                double h = flights.get(k).heightCm();
                rows.add(new double[]{contact, h, (h / 100.0) / contact});
            }
        }
        int m = rows.size();
        double[] c = new double[m], h = new double[m], r = new double[m];
        for (int k = 0; k < m; k++) {
            c[k] = rows.get(k)[0];
            h[k] = rows.get(k)[1];
            r[k] = rows.get(k)[2];
        }
        Integer[] idx = new Integer[m];
        for (int k = 0; k < m; k++) idx[k] = k;
        Arrays.sort(idx, (a, b) -> Double.compare(r[b], r[a]));
        int top = Math.min(5, m);
        double sr = 0, sh = 0, sc = 0;
        for (int k = 0; k < top; k++) {
            sr += r[idx[k]];
            sh += h[idx[k]];
            sc += c[idx[k]];
        }
        return new RsiResult(flights, c, h, r,
                top > 0 ? sr / top : 0, top > 0 ? sh / top : 0, top > 0 ? sc / top : 0);
    }

    private static double cross(long[] tNs, float[] mag, int a, int b, double thr, long t0) {
        double ta = (tNs[a] - t0) / 1e9, tb = (tNs[b] - t0) / 1e9;
        double ma = mag[a], mb = mag[b];
        if (mb == ma) return tb;
        double f = (thr - ma) / (mb - ma);
        if (f < 0) f = 0;
        if (f > 1) f = 1;
        return ta + f * (tb - ta);
    }
}
