package cl.saltosensor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Ilustraciones del protocolo, dibujadas con figuras de palitos (vista lateral, mirando a la derecha). */
public class IllustrationView extends View {

    public static final int PHONE_BACK = 0, CMJ = 1, ABALAKOV = 2, LANDING = 3, RSI = 4,
            BAR_PHONE = 5, SQUAT_ENC = 6, CALIB = 7, SJ = 8;

    // Poses: x,y (unidades de altura, y hacia arriba) para
    // cabeza, cuello, hombro, codo, mano, cadera, rodilla, tobillo, punta del pie
    private static final double[][] STAND = {{0, 1.76}, {0, 1.6}, {0, 1.52}, {-0.13, 1.26}, {-0.02, 1.0}, {0, 0.95}, {0, 0.5}, {0, 0.05}, {0.17, 0.0}};
    private static final double[][] SQUAT = {{0.12, 1.3}, {0.05, 1.16}, {0.04, 1.08}, {-0.08, 0.85}, {-0.24, 0.6}, {-0.28, 0.58}, {0.17, 0.52}, {0, 0.05}, {0.17, 0.0}};
    private static final double[][] SQUAT_HIPS = {{0.12, 1.3}, {0.05, 1.16}, {0.04, 1.08}, {-0.1, 0.86}, {-0.26, 0.62}, {-0.28, 0.58}, {0.17, 0.52}, {0, 0.05}, {0.17, 0.0}};
    private static final double[][] AIR = {{0, 2.16}, {0, 2.0}, {0, 1.92}, {-0.13, 1.66}, {-0.02, 1.4}, {0, 1.35}, {0, 0.9}, {0, 0.45}, {0.1, 0.33}};
    private static final double[][] AIR_BENT = {{0.02, 2.16}, {0, 2.0}, {0, 1.92}, {-0.13, 1.66}, {-0.02, 1.4}, {0, 1.35}, {0.28, 1.1}, {0.05, 0.78}, {0.2, 0.74}};
    private static final double[][] ARMS_BACK = {{0.12, 1.3}, {0.05, 1.16}, {0.04, 1.08}, {-0.22, 0.9}, {-0.46, 0.8}, {-0.28, 0.58}, {0.17, 0.52}, {0, 0.05}, {0.17, 0.0}};
    private static final double[][] AIR_ARMS_UP = {{0, 2.16}, {0, 2.0}, {0, 1.92}, {0.2, 2.1}, {0.34, 2.36}, {0, 1.35}, {0, 0.9}, {0, 0.45}, {0.1, 0.33}};
    private static final double[][] BAR_BACK_STAND = {{0.02, 1.76}, {0, 1.6}, {0, 1.52}, {-0.2, 1.42}, {-0.06, 1.5}, {0, 0.95}, {0, 0.5}, {0, 0.05}, {0.17, 0.0}};
    private static final double[][] BAR_BACK_SQUAT = {{0.16, 1.28}, {0.08, 1.14}, {0.06, 1.06}, {-0.14, 0.98}, {0.0, 1.04}, {-0.3, 0.56}, {0.18, 0.5}, {0, 0.05}, {0.17, 0.0}};

    private final int type;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint accent = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint green = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ground = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;

    public IllustrationView(Context c, int type) {
        super(c);
        this.type = type;
        d = getResources().getDisplayMetrics().density;
        stroke.setColor(Color.rgb(31, 58, 95));
        stroke.setStrokeWidth(3.2f * d);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStyle(Paint.Style.STROKE);
        fill.setColor(Color.rgb(31, 58, 95));
        accent.setColor(Color.rgb(200, 62, 46));
        accent.setStrokeWidth(3f * d);
        accent.setStrokeCap(Paint.Cap.ROUND);
        green.setColor(Color.rgb(46, 140, 80));
        green.setStrokeWidth(3f * d);
        green.setStyle(Paint.Style.STROKE);
        text.setColor(Color.rgb(70, 78, 90));
        text.setTextSize(12 * d);
        text.setTextAlign(Paint.Align.CENTER);
        ground.setColor(Color.rgb(180, 188, 200));
        ground.setStrokeWidth(2 * d);
        setBackgroundColor(Color.rgb(248, 250, 252));
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        float g = h - 26 * d;              // línea del suelo
        float u = (g - 10 * d) / 2.5f;     // unidad de altura
        c.drawLine(8 * d, g, w - 8 * d, g, ground);
        switch (type) {
            case PHONE_BACK: {
                float cx = w * 0.42f;
                figure(c, STAND, cx, g, u);
                // cinturón y teléfono en la zona lumbar (lado posterior = izquierda)
                c.drawLine(cx - 0.12f * u, g - 1.02f * u, cx + 0.1f * u, g - 1.02f * u, accent);
                RectF ph = new RectF(cx - 0.22f * u, g - 1.15f * u, cx - 0.1f * u, g - 0.9f * u);
                c.drawRoundRect(ph, 3 * d, 3 * d, accentFill());
                label(c, "Teléfono en la zona lumbar,", w * 0.75f, g - 1.4f * u);
                label(c, "cinturón elástico firme", w * 0.75f, g - 1.4f * u + 15 * d);
                arrow(c, w * 0.62f, g - 1.2f * u, cx - 0.05f * u, g - 1.05f * u);
                break;
            }
            case CMJ: {
                figure(c, STAND, w * 0.18f, g, u);
                figure(c, SQUAT, w * 0.5f, g, u);
                figure(c, AIR, w * 0.82f, g, u);
                label(c, "1. De pie", w * 0.18f, g + 18 * d);
                label(c, "2. Baja rápido", w * 0.5f, g + 18 * d);
                label(c, "3. Salta", w * 0.82f, g + 18 * d);
                break;
            }
            case SJ: {
                figure(c, SQUAT_HIPS, w * 0.3f, g, u);
                figure(c, AIR, w * 0.72f, g, u);
                label(c, "1. Mantén 90° por 2-3 s", w * 0.3f, g + 18 * d);
                label(c, "2. Salta sin rebote", w * 0.72f, g + 18 * d);
                break;
            }
            case ABALAKOV: {
                figure(c, ARMS_BACK, w * 0.3f, g, u);
                figure(c, AIR_ARMS_UP, w * 0.72f, g, u);
                label(c, "1. Brazos atrás", w * 0.3f, g + 18 * d);
                label(c, "2. Braceo y salto", w * 0.72f, g + 18 * d);
                break;
            }
            case LANDING: {
                figure(c, AIR, w * 0.27f, g, u);
                figure(c, AIR_BENT, w * 0.73f, g, u);
                label(c, "Bien: piernas extendidas", w * 0.27f, g + 18 * d);
                label(c, "Mal: rodillas flexionadas", w * 0.73f, g + 18 * d);
                c.drawCircle(w * 0.27f + 0.5f * u, g - 2.2f * u, 0.12f * u, green);
                float x = w * 0.73f + 0.5f * u, y = g - 2.2f * u, r = 0.1f * u;
                c.drawLine(x - r, y - r, x + r, y + r, accent);
                c.drawLine(x - r, y + r, x + r, y - r, accent);
                break;
            }
            case RSI: {
                for (int i = 0; i < 4; i++) {
                    float cx = w * (0.15f + 0.23f * i);
                    figure(c, i % 2 == 0 ? STAND : AIR, cx, g, u * 0.85f);
                }
                label(c, "10 saltos seguidos: contacto corto, tobillos rígidos", w / 2f, g + 18 * d);
                break;
            }
            case BAR_PHONE: {
                float y = h * 0.42f;
                Paint bar = new Paint(stroke);
                bar.setStrokeWidth(6 * d);
                c.drawLine(w * 0.05f, y, w * 0.95f, y, bar);
                c.drawRoundRect(new RectF(w * 0.08f, y - 34 * d, w * 0.14f, y + 34 * d), 4 * d, 4 * d, fill);
                c.drawRoundRect(new RectF(w * 0.86f, y - 34 * d, w * 0.92f, y + 34 * d), 4 * d, 4 * d, fill);
                // manos
                c.drawCircle(w * 0.36f, y, 9 * d, accentFill());
                c.drawCircle(w * 0.64f, y, 9 * d, accentFill());
                // teléfono junto al disco, por fuera de las manos
                c.drawRoundRect(new RectF(w * 0.18f, y - 26 * d, w * 0.24f, y + 26 * d), 4 * d, 4 * d, accentFill());
                c.drawLine(w * 0.17f, y - 8 * d, w * 0.25f, y - 8 * d, green);
                c.drawLine(w * 0.17f, y + 8 * d, w * 0.25f, y + 8 * d, green);
                label(c, "Teléfono fijo a la barra (velcro o cinta), por fuera de las manos", w / 2f, y + 56 * d);
                label(c, "No debe girar ni moverse durante la serie", w / 2f, y + 72 * d);
                break;
            }
            case CALIB: {
                figure(c, BAR_BACK_STAND, w * 0.35f, g, u);
                bar(c, w * 0.35f, g - 1.5f * u, u);
                label(c, "Quieto 2 s hasta el pitido", w * 0.72f, g - 1.4f * u);
                label(c, "(calibra la vertical)", w * 0.72f, g - 1.4f * u + 15 * d);
                break;
            }
            case SQUAT_ENC: {
                figure(c, BAR_BACK_STAND, w * 0.2f, g, u);
                bar(c, w * 0.2f, g - 1.5f * u, u);
                figure(c, BAR_BACK_SQUAT, w * 0.5f, g, u);
                bar(c, w * 0.5f + 0.02f * u, g - 1.04f * u, u);
                figure(c, BAR_BACK_STAND, w * 0.8f, g, u);
                bar(c, w * 0.8f, g - 1.5f * u, u);
                label(c, "Baja controlado", w * 0.5f, g + 18 * d);
                label(c, "Sube a máxima velocidad", w * 0.5f, g + 33 * d);
                label(c, "Pausa 1-2 s arriba", w * 0.8f, g + 18 * d);
                break;
            }
            default:
                break;
        }
    }

    private void figure(Canvas c, double[][] p, float cx, float g, float u) {
        float[] x = new float[p.length], y = new float[p.length];
        for (int i = 0; i < p.length; i++) {
            x[i] = (float) (cx + p[i][0] * u);
            y[i] = (float) (g - p[i][1] * u);
        }
        c.drawCircle(x[0], y[0], 0.12f * u, fill);
        line(c, x, y, 1, 5);   // tronco
        line(c, x, y, 2, 3);   // brazo
        line(c, x, y, 3, 4);
        line(c, x, y, 5, 6);   // pierna
        line(c, x, y, 6, 7);
        line(c, x, y, 7, 8);   // pie
    }

    private void bar(Canvas c, float cx, float y, float u) {
        c.drawCircle(cx - 0.08f * u, y, 0.07f * u, fill);
    }

    private void line(Canvas c, float[] x, float[] y, int a, int b) {
        c.drawLine(x[a], y[a], x[b], y[b], stroke);
    }

    private Paint accentFill() {
        Paint p = new Paint(accent);
        p.setStyle(Paint.Style.FILL);
        return p;
    }

    private void label(Canvas c, String s, float x, float y) {
        c.drawText(s, x, y, text);
    }

    private void arrow(Canvas c, float x1, float y1, float x2, float y2) {
        c.drawLine(x1, y1, x2, y2, accent);
        double ang = Math.atan2(y2 - y1, x2 - x1);
        float L = 8 * d;
        c.drawLine(x2, y2, (float) (x2 - L * Math.cos(ang - 0.5)), (float) (y2 - L * Math.sin(ang - 0.5)), accent);
        c.drawLine(x2, y2, (float) (x2 - L * Math.cos(ang + 0.5)), (float) (y2 - L * Math.sin(ang + 0.5)), accent);
    }
}
