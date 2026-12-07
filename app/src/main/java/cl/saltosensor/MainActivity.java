package cl.saltosensor;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity implements SensorEventListener {

    private static final int NAVY = Color.rgb(31, 58, 95);
    private static final int RED = Color.rgb(200, 62, 46);
    private static final int BG = Color.rgb(244, 246, 249);
    private static final int MAX_SAMPLES = 40000;
    private static final long COUNTDOWN_MS = 3000;
    private static final long ENC_CALIB_MS = 2000;
    private static final long ENC_MAX_MS = 60000;

    private enum State { IDLE, COUNTDOWN, RECORDING }
    private enum Mode { JUMP, ENCODER }

    private static final String[] TESTS = {"CMJ", "SJ", "Abalakov", "RSI 10/5"};
    private static final String[] EXERCISES = {"Sentadilla", "Press banca", "Peso muerto", "Otro"};

    /** Un intento o serie registrada, con su señal cruda para exportar. */
    private static final class Attempt {
        String date, participant, test;
        int number;
        double hz, flightS, heightCm, rsi, contactS, loadKg;
        int jumps;
        long[] t;
        float[] ax, ay, az, mag;
        int n;
        List<BarEncoder.Rep> reps = new ArrayList<>();
    }

    private SensorManager sm;
    private Sensor acc;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private State state = State.IDLE;
    private Mode mode = Mode.JUMP;

    private final long[] t = new long[MAX_SAMPLES];
    private final float[] ax = new float[MAX_SAMPLES], ay = new float[MAX_SAMPLES],
            az = new float[MAX_SAMPLES], mag = new float[MAX_SAMPLES];
    private int n = 0;

    private final List<Attempt> attempts = new ArrayList<>();
    private int testIndex = 0, exerciseIndex = 0;

    private FrameLayout content;
    private View jumpScreen, encScreen, protoScreen;
    private Button tabJump, tabEnc, tabProto;
    private TextView jResult, jDetail, jStatus, jHz, jList;
    private TextView eResult, eDetail, eStatus, eHz, eTable;
    private EditText participant, eParticipant, eLoad;
    private Button jMeasure, eMeasure;
    private PlotView jPlot, ePlot;
    private ToneGenerator tone;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sm = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        acc = sm != null ? sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
        try { tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 90); } catch (RuntimeException e) { tone = null; }
        setContentView(buildRoot());
        String info = acc == null ? "Este teléfono no tiene acelerómetro."
                : "Sensor: " + acc.getName() + " · máx. teórico "
                + (acc.getMinDelay() > 0 ? Math.round(1e6 / acc.getMinDelay()) + " Hz" : "s/d");
        jStatus.setText(info);
        eStatus.setText(info);
        if (acc == null) { jMeasure.setEnabled(false); eMeasure.setEnabled(false); }
        showTab(0);
    }

    // =====================================================================
    // Interfaz
    // =====================================================================

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private View buildRoot() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        jumpScreen = buildJumpScreen();
        encScreen = buildEncoderScreen();
        protoScreen = buildProtocolScreen();
        content.addView(jumpScreen);
        content.addView(encScreen);
        content.addView(protoScreen);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Color.WHITE);
        bar.setPadding(dp(4), dp(4), dp(4), dp(4));
        tabJump = tabButton("Salto");
        tabEnc = tabButton("Encoder");
        tabProto = tabButton("Protocolo");
        tabJump.setOnClickListener(v -> showTab(0));
        tabEnc.setOnClickListener(v -> showTab(1));
        tabProto.setOnClickListener(v -> showTab(2));
        bar.addView(tabJump, weight());
        bar.addView(tabEnc, weight());
        bar.addView(tabProto, weight());
        root.addView(bar);
        return root;
    }

    private Button tabButton(String s) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setBackgroundColor(Color.TRANSPARENT);
        return b;
    }

    private void showTab(int i) {
        if (state != State.IDLE) cancel("Medición cancelada.");
        jumpScreen.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
        encScreen.setVisibility(i == 1 ? View.VISIBLE : View.GONE);
        protoScreen.setVisibility(i == 2 ? View.VISIBLE : View.GONE);
        Button[] tabs = {tabJump, tabEnc, tabProto};
        for (int k = 0; k < 3; k++) {
            tabs[k].setTextColor(k == i ? RED : Color.GRAY);
            tabs[k].setTypeface(k == i ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        if (i == 1) mode = Mode.ENCODER;
        if (i == 0) mode = Mode.JUMP;
    }

    private LinearLayout screen(ScrollView[] holder, String title, String subtitle) {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(16), dp(16), dp(24));
        sv.addView(col);
        holder[0] = sv;
        TextView tt = new TextView(this);
        tt.setText(title);
        tt.setTextSize(26);
        tt.setTypeface(Typeface.DEFAULT_BOLD);
        tt.setTextColor(NAVY);
        col.addView(tt);
        TextView st = new TextView(this);
        st.setText(subtitle);
        st.setTextColor(Color.GRAY);
        col.addView(st);
        return col;
    }

    private View buildJumpScreen() {
        ScrollView[] h = new ScrollView[1];
        LinearLayout col = screen(h, "SaltoSensor", "Altura de salto por acelerómetro");

        participant = new EditText(this);
        participant.setHint("Participante (nombre o código)");
        participant.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        col.addView(participant, lp(dp(12)));

        RadioGroup rg = radioGroup(TESTS, 1000);
        rg.setOnCheckedChangeListener((g, id) -> testIndex = id - 1000);
        col.addView(rg, lp(dp(6)));

        LinearLayout card = card();
        jResult = big("— cm");
        card.addView(jResult);
        jDetail = centered("Tiempo de vuelo y frecuencia de muestreo", Color.DKGRAY);
        card.addView(jDetail);
        jHz = centered("", Color.GRAY);
        card.addView(jHz);
        col.addView(card, lp(dp(10)));

        jMeasure = bigButton("MEDIR");
        jMeasure.setOnClickListener(v -> onMeasure());
        col.addView(jMeasure, buttonLp());

        jStatus = centered("", Color.DKGRAY);
        jStatus.setPadding(0, dp(6), 0, 0);
        col.addView(jStatus);

        jPlot = new PlotView(this, "La señal del acelerómetro aparecerá aquí");
        LinearLayout.LayoutParams plp = lp(dp(10));
        plp.height = dp(150);
        col.addView(jPlot, plp);

        col.addView(actionRow(), lp(dp(10)));

        col.addView(sectionTitle("Intentos"), lp(dp(12)));
        jList = mono("Sin intentos todavía.");
        col.addView(jList);
        return h[0];
    }

    private View buildEncoderScreen() {
        ScrollView[] h = new ScrollView[1];
        LinearLayout col = screen(h, "Encoder", "Velocidad de barra con el teléfono fijo a la barra");

        eParticipant = new EditText(this);
        eParticipant.setHint("Participante (nombre o código)");
        eParticipant.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        col.addView(eParticipant, lp(dp(12)));

        eLoad = new EditText(this);
        eLoad.setHint("Carga (kg)");
        eLoad.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        col.addView(eLoad, lp(dp(4)));

        RadioGroup rg = radioGroup(EXERCISES, 2000);
        rg.setOnCheckedChangeListener((g, id) -> exerciseIndex = id - 2000);
        col.addView(rg, lp(dp(6)));

        LinearLayout card = card();
        eResult = big("— m/s");
        card.addView(eResult);
        eDetail = centered("Mejor velocidad media concéntrica (MCV)", Color.DKGRAY);
        card.addView(eDetail);
        eHz = centered("", Color.GRAY);
        card.addView(eHz);
        col.addView(card, lp(dp(10)));

        eMeasure = bigButton("INICIAR SERIE");
        eMeasure.setOnClickListener(v -> onMeasure());
        col.addView(eMeasure, buttonLp());

        eStatus = centered("", Color.DKGRAY);
        eStatus.setPadding(0, dp(6), 0, 0);
        col.addView(eStatus);

        ePlot = new PlotView(this, "La velocidad de la barra aparecerá aquí");
        LinearLayout.LayoutParams plp = lp(dp(10));
        plp.height = dp(150);
        col.addView(ePlot, plp);

        col.addView(sectionTitle("Repeticiones de la última serie"), lp(dp(12)));
        eTable = mono("Rep   MCV    Pico   ROM    Pérdida");
        col.addView(eTable);

        col.addView(actionRow(), lp(dp(12)));
        return h[0];
    }

    private View buildProtocolScreen() {
        ScrollView[] h = new ScrollView[1];
        LinearLayout col = screen(h, "Protocolo", "Cómo medir para obtener datos fiables");

        col.addView(sectionTitle("Salto · preparación"), lp(dp(14)));
        addIll(col, IllustrationView.PHONE_BACK);
        para(col, "1. Fija el teléfono en la zona lumbar, sobre el sacro, con un cinturón elástico firme. "
                + "Pantalla hacia afuera. No debe moverse ni rebotar.\n"
                + "2. Calentamiento: 5 min de trote suave, movilidad de cadera y tobillo, y 3 saltos submáximos.\n"
                + "3. Escribe el participante y elige el test.\n"
                + "4. Pulsa MEDIR y quédate completamente quieto durante la cuenta de 3 s. Salta al pitido.");

        col.addView(sectionTitle("CMJ (salto con contramovimiento)"), lp(dp(14)));
        addIll(col, IllustrationView.CMJ);
        para(col, "Manos en la cintura todo el salto. Desde de pie, baja rápido hasta unos 90° de rodilla "
                + "y salta lo más alto posible en un solo movimiento continuo.");

        col.addView(sectionTitle("SJ (squat jump)"), lp(dp(14)));
        addIll(col, IllustrationView.SJ);
        para(col, "Manos en la cintura. Baja a 90° de rodilla, mantén la posición 2-3 s y salta sin "
                + "volver a bajar (sin contramovimiento).");

        col.addView(sectionTitle("Abalakov"), lp(dp(14)));
        addIll(col, IllustrationView.ABALAKOV);
        para(col, "Igual que el CMJ, pero con braceo libre: lleva los brazos atrás al bajar y lánzalos "
                + "hacia arriba al despegar.");

        col.addView(sectionTitle("Aterrizaje"), lp(dp(14)));
        addIll(col, IllustrationView.LANDING);
        para(col, "Mantén las piernas extendidas en el aire y cae sobre las puntas de los pies, en el mismo "
                + "lugar del despegue. Flexionar las rodillas o los tobillos antes de tocar el suelo alarga "
                + "el tiempo de vuelo y sobreestima la altura.");

        col.addView(sectionTitle("RSI 10/5"), lp(dp(14)));
        addIll(col, IllustrationView.RSI);
        para(col, "Haz 10 saltos seguidos, máximos y con el menor contacto posible (tobillos rígidos, "
                + "rodillas casi extendidas). La app calcula el RSI de cada salto (altura / contacto) y "
                + "promedia los 5 mejores.");

        col.addView(sectionTitle("Intentos no válidos"), lp(dp(14)));
        para(col, "• Se movió o soltó el cinturón.\n• Despegó o cayó con las rodillas flexionadas.\n"
                + "• Se desplazó hacia adelante o atrás.\n• Sacó las manos de la cintura (CMJ y SJ).\n"
                + "• En el SJ, hizo contramovimiento antes de saltar.\n"
                + "Haz 3 intentos válidos con 1 min de descanso y usa el mejor o el promedio, según tu protocolo.");

        col.addView(sectionTitle("Encoder · preparación"), lp(dp(18)));
        addIll(col, IllustrationView.BAR_PHONE);
        para(col, "1. Fija el teléfono a la barra con velcro o cinta, por fuera de las manos y cerca del disco. "
                + "Debe quedar rígido: si gira o se mueve, la velocidad será errónea.\n"
                + "2. Anota la carga y elige el ejercicio.");

        col.addView(sectionTitle("Calibración"), lp(dp(14)));
        addIll(col, IllustrationView.CALIB);
        para(col, "Pulsa INICIAR SERIE con la barra en posición inicial y quédate quieto 2 s hasta el "
                + "pitido: en ese tiempo la app calcula la dirección vertical.");

        col.addView(sectionTitle("Ejecución de la serie"), lp(dp(14)));
        addIll(col, IllustrationView.SQUAT_ENC);
        para(col, "Baja controlado y sube a la máxima velocidad posible. Haz una pausa de 1-2 s arriba "
                + "entre repeticiones: la app usa esa pausa para corregir la deriva del sensor. "
                + "Al terminar, pulsa TERMINAR SERIE.\n\n"
                + "Variables: MCV = velocidad media concéntrica; Pico = velocidad máxima; ROM = recorrido "
                + "concéntrico; Pérdida = caída de la MCV respecto de la mejor repetición.");

        col.addView(sectionTitle("Exportar datos"), lp(dp(14)));
        para(col, "Exportar CSV guarda en Descargas/SaltoSensor tres archivos: resultados de salto, "
                + "repeticiones del encoder y señal cruda de todos los registros (t, ax, ay, az), útil para "
                + "el estudio de validación.");
        return h[0];
    }

    private void addIll(LinearLayout col, int type) {
        IllustrationView v = new IllustrationView(this, type);
        LinearLayout.LayoutParams p = lp(dp(6));
        p.height = dp(type == IllustrationView.BAR_PHONE ? 170 : 210);
        col.addView(v, p);
    }

    private void para(LinearLayout col, String s) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(15);
        tv.setLineSpacing(dp(2), 1f);
        tv.setTextColor(Color.rgb(40, 44, 52));
        col.addView(tv, lp(dp(6)));
    }

    private LinearLayout actionRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button del = smallButton("Borrar último");
        del.setOnClickListener(v -> {
            if (!attempts.isEmpty()) attempts.remove(attempts.size() - 1);
            refreshList();
            Toast.makeText(this, "Último registro borrado.", Toast.LENGTH_SHORT).show();
        });
        Button exp = smallButton("Exportar CSV");
        exp.setOnClickListener(v -> exportCsv());
        Button proto = smallButton("Protocolo");
        proto.setOnClickListener(v -> showTab(2));
        row.addView(del, weight());
        row.addView(exp, weight());
        row.addView(proto, weight());
        return row;
    }

    private RadioGroup radioGroup(String[] items, int base) {
        RadioGroup rg = new RadioGroup(this);
        rg.setOrientation(RadioGroup.HORIZONTAL);
        for (int i = 0; i < items.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(items[i]);
            rb.setTextSize(13);
            rb.setId(base + i);
            rg.addView(rb);
        }
        rg.check(base);
        return rg;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(12), dp(16), dp(12), dp(16));
        card.setBackground(rounded(Color.WHITE));
        return card;
    }

    private TextView big(String s) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(52);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(NAVY);
        return tv;
    }

    private TextView centered(String s, int color) {
        TextView tv = new TextView(this);
        tv.setGravity(Gravity.CENTER);
        tv.setText(s);
        tv.setTextColor(color);
        return tv;
    }

    private TextView mono(String s) {
        TextView tv = new TextView(this);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(12);
        tv.setText(s);
        return tv;
    }

    private TextView sectionTitle(String s) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(17);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(NAVY);
        return tv;
    }

    private Button bigButton(String s) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(20);
        b.setTextColor(Color.WHITE);
        b.setBackground(rounded(RED));
        return b;
    }

    private LinearLayout.LayoutParams buttonLp() {
        LinearLayout.LayoutParams p = lp(dp(12));
        p.height = dp(64);
        return p;
    }

    private LinearLayout.LayoutParams lp(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = top;
        return p;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        p.setMargins(dp(2), 0, dp(2), 0);
        return p;
    }

    private Button smallButton(String s) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(13);
        return b;
    }

    private GradientDrawable rounded(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(14));
        return g;
    }

    // =====================================================================
    // Medición
    // =====================================================================

    private Button measureButton() { return mode == Mode.JUMP ? jMeasure : eMeasure; }
    private TextView statusView() { return mode == Mode.JUMP ? jStatus : eStatus; }
    private String idleLabel() { return mode == Mode.JUMP ? "MEDIR" : "INICIAR SERIE"; }

    private void onMeasure() {
        if (state == State.RECORDING && mode == Mode.ENCODER) { finishRecording(); return; }
        if (state != State.IDLE) { cancel("Medición cancelada."); return; }
        n = 0;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        sm.registerListener(this, acc, SensorManager.SENSOR_DELAY_FASTEST);
        if (mode == Mode.ENCODER) {
            // se registra desde el inicio: los primeros 2 s quietos calibran la vertical
            state = State.RECORDING;
            eMeasure.setText("TERMINAR SERIE");
            eStatus.setText("Quieto con la barra… calibrando");
            handler.postDelayed(() -> {
                if (state != State.RECORDING) return;
                beep(ToneGenerator.TONE_PROP_BEEP2, 250);
                eStatus.setText("¡Comienza la serie! Pausa 1-2 s arriba entre repeticiones.");
            }, ENC_CALIB_MS);
            handler.postDelayed(this::finishRecording, ENC_MAX_MS);
            return;
        }
        state = State.COUNTDOWN;
        jMeasure.setText("CANCELAR");
        final long start = SystemClock.uptimeMillis();
        handler.post(new Runnable() {
            @Override public void run() {
                if (state != State.COUNTDOWN) return;
                long left = COUNTDOWN_MS - (SystemClock.uptimeMillis() - start);
                if (left > 0) {
                    jStatus.setText("Ponte en posición y quédate quieto… " + (left / 1000 + 1));
                    handler.postDelayed(this, 200);
                } else {
                    startJumpRecording();
                }
            }
        });
    }

    private void startJumpRecording() {
        state = State.RECORDING;
        n = 0;
        beep(ToneGenerator.TONE_PROP_BEEP2, 250);
        boolean rsi = testIndex == 3;
        jStatus.setText(rsi ? "¡Salta 10 veces seguidas! (rápido y alto)" : "¡SALTA!");
        handler.postDelayed(this::finishRecording, rsi ? 12000 : 4000);
    }

    private void cancel(String msg) {
        handler.removeCallbacksAndMessages(null);
        if (sm != null) sm.unregisterListener(this);
        state = State.IDLE;
        measureButton().setText(idleLabel());
        statusView().setText(msg);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void finishRecording() {
        if (state != State.RECORDING) return;
        handler.removeCallbacksAndMessages(null);
        sm.unregisterListener(this);
        state = State.IDLE;
        measureButton().setText(idleLabel());
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        beep(ToneGenerator.TONE_PROP_ACK, 200);
        if (mode == Mode.ENCODER) analyzeEncoder(); else analyzeJump();
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        if (state != State.RECORDING || n >= MAX_SAMPLES) return;
        float x = e.values[0], y = e.values[1], z = e.values[2];
        t[n] = e.timestamp;
        ax[n] = x; ay[n] = y; az[n] = z;
        mag[n] = (float) Math.sqrt(x * x + y * y + z * z);
        n++;
    }

    @Override public void onAccuracyChanged(Sensor s, int a) {}

    private Attempt newAttempt(String who, String test) {
        Attempt a = new Attempt();
        a.date = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
        a.participant = who;
        a.test = test;
        a.hz = JumpDetector.samplingHz(t, n);
        a.n = n;
        a.t = copy(t, n); a.ax = copy(ax, n); a.ay = copy(ay, n); a.az = copy(az, n); a.mag = copy(mag, n);
        return a;
    }

    private int nextNumber(Attempt a) {
        int k = 1;
        for (Attempt o : attempts) if (o.test.equals(a.test) && o.participant.equals(a.participant)) k++;
        return k;
    }

    private void analyzeJump() {
        List<JumpDetector.Flight> flights = JumpDetector.findFlights(t, mag, n);
        Attempt a = newAttempt(participant.getText().toString().trim(), TESTS[testIndex]);
        jHz.setText(String.format(Locale.US, "Muestreo real: %.0f Hz (%d muestras)", a.hz, n));
        double[] ts = new double[n], g = new double[n];
        for (int i = 0; i < n; i++) { ts[i] = (t[i] - t[0]) / 1e9; g[i] = mag[i] / JumpDetector.G; }
        List<double[]> spans = new ArrayList<>();
        boolean valid;
        if (testIndex == 3) {
            JumpDetector.RsiResult r = JumpDetector.rsi(flights);
            for (JumpDetector.Flight f : flights) spans.add(new double[]{f.takeoff, f.landing});
            a.jumps = r.validJumps();
            a.rsi = r.best5Rsi;
            a.heightCm = r.best5HeightCm;
            a.contactS = r.best5ContactS;
            valid = r.validJumps() >= 5;
            if (valid) {
                jResult.setText(String.format(Locale.US, "RSI %.2f", a.rsi));
                jDetail.setText(String.format(Locale.US,
                        "Mejores 5: altura %.1f cm · contacto %.0f ms · %d saltos válidos",
                        a.heightCm, a.contactS * 1000, a.jumps));
            } else {
                jResult.setText("—");
                jDetail.setText("Se detectaron " + a.jumps + " saltos con contacto válido (mínimo 5).");
            }
        } else {
            JumpDetector.Flight f = JumpDetector.bestJump(flights);
            a.jumps = flights.size();
            valid = f != null;
            if (f != null) {
                spans.add(new double[]{f.takeoff, f.landing});
                a.flightS = f.flightTime();
                a.heightCm = f.heightCm();
                jResult.setText(String.format(Locale.US, "%.1f cm", a.heightCm));
                jDetail.setText(String.format(Locale.US, "Tiempo de vuelo %.0f ms", a.flightS * 1000));
            } else {
                jResult.setText("— cm");
                jDetail.setText("No se detectó la fase de vuelo.");
            }
        }
        jPlot.setData(ts, g, 0, 5, 1.0, "1 g", spans);
        if (valid) {
            a.number = nextNumber(a);
            attempts.add(a);
            jStatus.setText("Intento guardado.");
        } else {
            jStatus.setText("Intento no válido: revisa la sujeción del teléfono y repite.");
        }
        refreshList();
    }

    private void analyzeEncoder() {
        BarEncoder.Result r = BarEncoder.analyze(t, ax, ay, az, n);
        Attempt a = newAttempt(eParticipant.getText().toString().trim(), "Encoder " + EXERCISES[exerciseIndex]);
        try { a.loadKg = Double.parseDouble(eLoad.getText().toString().replace(',', '.')); }
        catch (NumberFormatException ex) { a.loadKg = 0; }
        a.reps = r.reps;
        eHz.setText(String.format(Locale.US, "Muestreo real: %.0f Hz (%d muestras)", a.hz, n));
        List<double[]> spans = new ArrayList<>();
        double vMax = 0.5;
        for (BarEncoder.Rep p : r.reps) {
            spans.add(new double[]{p.start, p.end});
            vMax = Math.max(vMax, p.peakVel);
        }
        ePlot.setData(r.tS, r.vel, -vMax * 1.1, vMax * 1.1, 0, "0 m/s", spans);

        StringBuilder sb = new StringBuilder("Rep   MCV    Pico   ROM    Pérdida\n");
        for (BarEncoder.Rep p : r.reps) {
            sb.append(String.format(Locale.US, "%-5d %.2f   %.2f   %.2f   %4.1f %%%n",
                    p.number, p.meanVel, p.peakVel, p.rom, p.lossPct));
        }
        eTable.setText(sb.toString());

        if (!r.calibrated) {
            eResult.setText("— m/s");
            eDetail.setText("No se pudo calibrar: quédate quieto 2 s al inicio.");
            eStatus.setText("Serie no válida: repítela.");
            return;
        }
        if (r.reps.isEmpty()) {
            eResult.setText("— m/s");
            eDetail.setText("No se detectaron repeticiones.");
            eStatus.setText("Revisa que el teléfono esté fijo y haz pausas arriba.");
            return;
        }
        eResult.setText(String.format(Locale.US, "%.2f m/s", r.bestMeanVel));
        eDetail.setText(String.format(Locale.US, "Mejor MCV · %d reps · pérdida de velocidad %.1f %%",
                r.reps.size(), r.setLossPct));
        a.number = nextNumber(a);
        attempts.add(a);
        eStatus.setText("Serie guardada.");
        refreshList();
    }

    private static long[] copy(long[] s, int n) { long[] d = new long[n]; System.arraycopy(s, 0, d, 0, n); return d; }
    private static float[] copy(float[] s, int n) { float[] d = new float[n]; System.arraycopy(s, 0, d, 0, n); return d; }

    private void refreshList() {
        StringBuilder sb = new StringBuilder();
        for (Attempt a : attempts) {
            if (a.test.startsWith("Encoder")) continue;
            String who = a.participant.isEmpty() ? "(sin nombre)" : a.participant;
            if (a.test.startsWith("RSI")) {
                sb.append(String.format(Locale.US, "%s · %s #%d · RSI %.2f · %.1f cm · %.0f ms · %.0f Hz%n",
                        who, a.test, a.number, a.rsi, a.heightCm, a.contactS * 1000, a.hz));
            } else {
                sb.append(String.format(Locale.US, "%s · %s #%d · %.1f cm · vuelo %.0f ms · %.0f Hz%n",
                        who, a.test, a.number, a.heightCm, a.flightS * 1000, a.hz));
            }
        }
        jList.setText(sb.length() == 0 ? "Sin intentos todavía." : sb.toString());
    }

    private void beep(int type, int ms) {
        if (tone != null) tone.startTone(type, ms);
    }

    // =====================================================================
    // Exportación
    // =====================================================================

    private void exportCsv() {
        if (attempts.isEmpty()) { Toast.makeText(this, "No hay registros para exportar.", Toast.LENGTH_SHORT).show(); return; }
        StringBuilder jumps = new StringBuilder(
                "fecha,participante,test,intento,altura_cm,tiempo_vuelo_s,rsi,contacto_s,saltos_detectados,frecuencia_hz,muestras\n");
        StringBuilder enc = new StringBuilder(
                "fecha,participante,ejercicio,serie,carga_kg,repeticion,mcv_ms,pico_ms,rom_m,perdida_pct,frecuencia_hz\n");
        StringBuilder raw = new StringBuilder("participante,test,intento,t_s,ax,ay,az,magnitud\n");
        boolean hasJ = false, hasE = false;
        for (Attempt a : attempts) {
            if (a.test.startsWith("Encoder")) {
                hasE = true;
                for (BarEncoder.Rep p : a.reps) {
                    enc.append(String.format(Locale.US, "%s,%s,%s,%d,%.1f,%d,%.3f,%.3f,%.3f,%.1f,%.1f%n",
                            a.date, csv(a.participant), a.test.substring(8), a.number, a.loadKg,
                            p.number, p.meanVel, p.peakVel, p.rom, p.lossPct, a.hz));
                }
            } else {
                hasJ = true;
                jumps.append(String.format(Locale.US, "%s,%s,%s,%d,%.2f,%.4f,%.3f,%.4f,%d,%.1f,%d%n",
                        a.date, csv(a.participant), a.test, a.number, a.heightCm, a.flightS, a.rsi, a.contactS,
                        a.jumps, a.hz, a.n));
            }
            for (int i = 0; i < a.n; i++) {
                raw.append(String.format(Locale.US, "%s,%s,%d,%.5f,%.4f,%.4f,%.4f,%.4f%n",
                        csv(a.participant), a.test, a.number, (a.t[i] - a.t[0]) / 1e9,
                        a.ax[i], a.ay[i], a.az[i], a.mag[i]));
            }
        }
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String where = null;
        boolean ok = true;
        if (hasJ) { where = save("SaltoSensor_saltos_" + stamp + ".csv", jumps.toString()); ok = where != null; }
        if (hasE && ok) { where = save("SaltoSensor_encoder_" + stamp + ".csv", enc.toString()); ok = where != null; }
        if (ok) { where = save("SaltoSensor_senal_" + stamp + ".csv", raw.toString()); ok = where != null; }
        if (ok) {
            Toast.makeText(this, "Guardado en " + where, Toast.LENGTH_LONG).show();
            statusView().setText("CSV guardados en " + where);
        } else {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_SUBJECT, "SaltoSensor resultados " + stamp);
            i.putExtra(Intent.EXTRA_TEXT, jumps.toString() + "\n" + enc.toString());
            startActivity(Intent.createChooser(i, "Compartir resultados"));
        }
    }

    private static String csv(String s) {
        return s.contains(",") || s.contains("\"") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

    /** Guarda en Descargas/SaltoSensor (Android 10+) o en la carpeta de la app. Devuelve la carpeta o null. */
    private String save(String name, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, "text/csv");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SaltoSensor");
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) return null;
                OutputStream os = getContentResolver().openOutputStream(uri);
                if (os == null) return null;
                try { os.write(bytes); } finally { os.close(); }
                return "Descargas/SaltoSensor";
            } else {
                File dir = getExternalFilesDir(null);
                if (dir == null) return null;
                FileOutputStream fos = new FileOutputStream(new File(dir, name));
                try { fos.write(bytes); } finally { fos.close(); }
                return dir.getAbsolutePath();
            }
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (state != State.IDLE) cancel("Medición cancelada (la app pasó a segundo plano).");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (tone != null) tone.release();
    }
}
