package cl.saltosensor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** Gráfico de una serie temporal con tramos resaltados (vuelos o fases concéntricas). */
public class PlotView extends View {

    private double[] t = new double[0];
    private double[] y = new double[0];
    private double yMin = 0, yMax = 1, ref = Double.NaN;
    private String refLabel = "", empty;
    private List<double[]> spans = new ArrayList<>();

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint span = new Paint();
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

    public PlotView(Context c, String emptyText) {
        super(c);
        empty = emptyText;
        float d = getResources().getDisplayMetrics().density;
        line.setColor(Color.rgb(31, 58, 95));
        line.setStrokeWidth(1.6f * d);
        line.setStyle(Paint.Style.STROKE);
        grid.setColor(Color.rgb(190, 198, 210));
        grid.setStrokeWidth(1f * d);
        span.setColor(Color.argb(70, 46, 160, 90));
        text.setColor(Color.rgb(90, 98, 110));
        text.setTextSize(11 * d);
        setBackgroundColor(Color.WHITE);
    }

    public void setData(double[] t, double[] y, double yMin, double yMax,
                        double ref, String refLabel, List<double[]> spans) {
        this.t = t;
        this.y = y;
        this.yMin = yMin;
        this.yMax = yMax;
        this.ref = ref;
        this.refLabel = refLabel;
        this.spans = spans != null ? spans : new ArrayList<double[]>();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        float pad = 6 * getResources().getDisplayMetrics().density;
        if (t.length < 2) {
            c.drawText(empty, pad, h / 2f, text);
            return;
        }
        double tMax = t[t.length - 1] > 0 ? t[t.length - 1] : 1;
        for (double[] s : spans) {
            c.drawRect((float) (s[0] / tMax * w), 0, (float) (s[1] / tMax * w), h, span);
        }
        if (!Double.isNaN(ref)) {
            float yr = py(ref, h, pad);
            c.drawLine(0, yr, w, yr, grid);
            c.drawText(refLabel, pad, yr - pad / 2, text);
        }
        Path p = new Path();
        for (int i = 0; i < t.length; i++) {
            float x = (float) (t[i] / tMax * w);
            float yy = py(y[i], h, pad);
            if (i == 0) p.moveTo(x, yy); else p.lineTo(x, yy);
        }
        c.drawPath(p, line);
    }

    private float py(double v, int h, float pad) {
        double cl = Math.max(yMin, Math.min(yMax, v));
        return (float) (h - pad - (cl - yMin) / (yMax - yMin) * (h - 2 * pad));
    }
}
