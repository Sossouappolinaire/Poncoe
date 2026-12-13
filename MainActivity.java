package com.solfege.mesure;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final String[] NOTES = {"do", "ré", "mi", "fa", "sol", "la", "ti"};
    private static final double[] FREQ = {261.63, 293.66, 329.63, 349.23, 392.00, 440.00, 493.88};
    private static final float[] SEMI = {0, 2, 4, 5, 7, 9, 11};
    private static final int RATE = 22050;

    // Types de sons du piano : nom, rapports de fréquence, amplitudes, déclin (base, pas),
    // attaque (s), vibrato/trémolo (Hz, profondeur)
    private static final String[] TIMBRES = {
            "Piano", "Piano électrique", "Orgue", "Flûte",
            "Guitare", "Vibraphone", "Boîte à musique", "Synthé",
            "Piccolo", "Trompette", "Saxophone"
    };
    private static final double[][] T_RATIO = {
            {1, 2, 3, 4, 5, 6},
            {1, 2, 3, 4, 5},
            {1, 2, 3, 4, 5, 6},
            {1, 2, 3},
            {1, 2, 3, 4, 5, 6, 7},
            {1, 4, 10},
            {1, 2.76, 5.40, 8.93},
            {1, 3, 5, 7, 9},
            {1, 2, 3},
            {1, 2, 3, 4, 5, 6, 7, 8},
            {1, 2, 3, 4, 5, 6, 7, 8}
    };
    private static final double[][] T_AMP = {
            {1.0, 0.5, 0.3, 0.2, 0.1, 0.05},
            {1.0, 0.1, 0.4, 0.05, 0.15},
            {1.0, 0.8, 0.6, 0.5, 0.3, 0.2},
            {1.0, 0.15, 0.05},
            {1.0, 0.6, 0.4, 0.25, 0.15, 0.1, 0.05},
            {1.0, 0.3, 0.1},
            {1.0, 0.6, 0.4, 0.25},
            {1.0, 0.33, 0.2, 0.14, 0.11},
            {1.0, 0.12, 0.04},
            {0.6, 1.0, 0.9, 0.7, 0.5, 0.35, 0.2, 0.1},
            {1.0, 0.5, 0.8, 0.3, 0.5, 0.2, 0.25, 0.1}
    };
    // {déclin de base, pas par harmonique, attaque, vibrato Hz, vibrato profondeur}
    private static final double[][] T_ENV = {
            {1.2, 1.2, 0.005, 0, 0},
            {1.5, 1.5, 0.003, 4.5, 0.15},
            {0.0, 0.0, 0.020, 0, 0},
            {0.3, 0.2, 0.060, 5.0, 0.20},
            {3.0, 1.5, 0.002, 0, 0},
            {1.5, 1.0, 0.003, 5.5, 0.30},
            {2.0, 1.0, 0.002, 0, 0},
            {0.5, 0.3, 0.010, 0, 0},
            {0.3, 0.2, 0.040, 6.0, 0.15},
            {0.4, 0.1, 0.030, 5.0, 0.08},
            {0.3, 0.1, 0.040, 5.0, 0.12}
    };

    private final AudioTrack[] pianos = new AudioTrack[7];
    private final AudioTrack[] voices = new AudioTrack[7];
    private TextToSpeech tts;
    private boolean ttsReady = false;

    // Réglages
    private final boolean[] selected = {true, true, true, true, true, true, true};
    private int temps = 4;
    private int bpm = 60;
    private int voiceVol = 100;  // 0..100
    private int pianoVol = 80;   // 0..100
    private int contrast = 100;  // 0..200 (% d'écart de hauteur de la voix entre les notes)
    private int notePct = 92;    // 50..100 (% du temps occupé par la note)
    private int offsetMs = 0;    // -300..300 (voix par rapport au piano)
    private int timbre = 0;      // type de son du piano (index dans TIMBRES)
    private String pianoKey = "";

    private boolean running = false;
    private int beat = 0;
    private int noteIdx = 0;

    // Préparation des voix
    private boolean preparing = false;
    private boolean cancelPrep = false;
    private int[] prepList;
    private int prepPos = 0;
    private double noteLenMs = 900;
    private int srLast = 22050;
    private String lastKey = "";
    private String curKey = "";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView noteView, infoView;
    private Button startBtn;

    private final Runnable watchdog = new Runnable() {
        @Override
        public void run() {
            if (preparing) {
                cancelPrep = true;
                finishPrep(false);
            }
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            List<String> list = chosenNotes();
            if (list.isEmpty()) {
                stopPlay();
                return;
            }
            String n = list.get(noteIdx % list.size());
            int ni = java.util.Arrays.asList(NOTES).indexOf(n);
            noteView.setText(n);
            infoView.setText("Temps " + (beat + 1) + " / " + temps);
            playNote(ni, beat == 0 ? 1.0f : 0.8f);
            noteIdx++;
            beat++;
            if (beat >= temps) beat = 0;
            handler.postDelayed(this, 60000L / bpm);
        }
    };

    private void playNote(int ni, float accent) {
        final AudioTrack pi = pianos[ni];
        final AudioTrack vo = voices[ni];
        final float pv = accent * pianoVol / 100f;
        final float vv = accent * voiceVol / 100f;
        if (offsetMs >= 0) {
            startTrack(pi, pv);
            if (offsetMs == 0) {
                startTrack(vo, vv);
            } else {
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (running) startTrack(vo, vv);
                    }
                }, offsetMs);
            }
        } else {
            startTrack(vo, vv);
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (running) startTrack(pi, pv);
                }
            }, -offsetMs);
        }
    }

    private void startTrack(AudioTrack tr, float vol) {
        if (tr == null) return;
        try {
            tr.stop();
            tr.reloadStaticData();
            tr.setVolume(vol);
            tr.play();
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        loadPrefs();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(40, 40, 40, 40);
        root.setBackgroundColor(Color.WHITE);

        noteView = new TextView(this);
        noteView.setText("—");
        noteView.setTextSize(90);
        noteView.setTypeface(Typeface.DEFAULT_BOLD);
        noteView.setGravity(Gravity.CENTER);
        noteView.setTextColor(Color.parseColor("#1A237E"));
        root.addView(noteView);

        infoView = new TextView(this);
        infoView.setTextSize(20);
        infoView.setGravity(Gravity.CENTER);
        infoView.setPadding(0, 0, 0, 60);
        root.addView(infoView);
        refreshInfo();

        Button regle = new Button(this);
        regle.setText("Règle");
        regle.setTextSize(20);
        regle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (preparing) return;
                if (running) stopPlay();
                showRegle();
            }
        });
        root.addView(regle, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        startBtn = new Button(this);
        startBtn.setText("Démarrer");
        startBtn.setTextSize(20);
        startBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (running) stopPlay(); else startPlay();
            }
        });
        root.addView(startBtn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        setContentView(root);

        tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int status) {
                if (status != TextToSpeech.SUCCESS) {
                    Toast.makeText(MainActivity.this, "Synthèse vocale indisponible", Toast.LENGTH_LONG).show();
                    return;
                }
                tts.setLanguage(Locale.FRENCH);
                chooseFemaleVoice();
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String id) {
                    }

                    @Override
                    public void onDone(final String id) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                onSynthDone(id, true);
                            }
                        });
                    }

                    @Override
                    public void onError(final String id) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                onSynthDone(id, false);
                            }
                        });
                    }
                });
                ttsReady = true;
            }
        });
    }

    // ---------- Piano (durée = durée de la note) ----------

    private void buildPianos(int lenMs) {
        int len = RATE * lenMs / 1000;
        if (len < 2000) len = 2000;
        int fade = RATE / 20; // 50 ms
        int tb = Math.max(0, Math.min(timbre, TIMBRES.length - 1));
        double[] ratio = T_RATIO[tb];
        double[] amp = T_AMP[tb];
        double[] env = T_ENV[tb];
        for (int i = 0; i < FREQ.length; i++) {
            double[] raw = new double[len];
            double peak = 1e-9;
            for (int k = 0; k < len; k++) {
                double t = (double) k / RATE;
                double v = 0;
                for (int h = 0; h < amp.length; h++) {
                    v += amp[h] * Math.exp(-t * (env[0] + h * env[1]))
                            * Math.sin(2 * Math.PI * FREQ[i] * ratio[h] * t);
                }
                double e = Math.min(1.0, t / env[2]);
                if (env[3] > 0) e *= 1.0 - env[4] + env[4] * (0.5 + 0.5 * Math.sin(2 * Math.PI * env[3] * t));
                if (k > len - fade) e *= (double) (len - k) / fade;
                raw[k] = v * e;
                if (Math.abs(raw[k]) > peak) peak = Math.abs(raw[k]);
            }
            short[] buf = new short[len];
            double g = 12000.0 / peak;
            for (int k = 0; k < len; k++) buf[k] = (short) (raw[k] * g);
            if (pianos[i] != null) pianos[i].release();
            AudioTrack tr = new AudioTrack(AudioManager.STREAM_MUSIC, RATE,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    len * 2, AudioTrack.MODE_STATIC);
            tr.write(buf, 0, len);
            pianos[i] = tr;
        }
    }

    // ---------- Voix : fabriquée à la durée exacte de la note ----------

    private float pitchFor(int ni) {
        return (float) Math.pow(2, (SEMI[ni] - 5.5) * (contrast / 100.0) / 12.0);
    }

    private File wavFile(int ni, int stage) {
        return new File(getCacheDir(), "v" + ni + "_" + stage + ".wav");
    }

    private void synth(int ni, int stage, float rate) {
        try {
            tts.setSpeechRate(rate);
            tts.setPitch(pitchFor(ni));
            File f = wavFile(ni, stage);
            if (f.exists()) f.delete();
            int r = tts.synthesizeToFile(NOTES[ni], null, f, "p" + stage + ":" + ni);
            if (r != TextToSpeech.SUCCESS) {
                voices[ni] = null;
                prepPos++;
                stepPrepare();
            }
        } catch (Exception e) {
            voices[ni] = null;
            prepPos++;
            stepPrepare();
        }
    }

    private void stepPrepare() {
        if (cancelPrep) {
            finishPrep(false);
            return;
        }
        if (prepPos >= prepList.length) {
            finishPrep(true);
            return;
        }
        synth(prepList[prepPos], 1, 1.0f);
    }

    private void onSynthDone(String id, boolean ok) {
        if (!preparing || id == null || id.length() < 4 || id.charAt(0) != 'p') return;
        int stage = id.charAt(1) - '0';
        int ni;
        try {
            ni = Integer.parseInt(id.substring(3));
        } catch (Exception e) {
            return;
        }
        if (cancelPrep) {
            finishPrep(false);
            return;
        }
        try {
            if (!ok) throw new IOException("synth");
            short[] pcm = trim(readWav(wavFile(ni, stage)));
            if (stage == 1) {
                double nat = pcm.length * 1000.0 / srLast;
                float rate = (float) Math.max(0.25, Math.min(3.0, nat / noteLenMs));
                synth(ni, 2, rate);
            } else {
                buildVoice(ni, pcm);
                prepPos++;
                stepPrepare();
            }
        } catch (Exception e) {
            voices[ni] = null;
            prepPos++;
            stepPrepare();
        }
    }

    private void buildVoice(int ni, short[] pcm) {
        int target = (int) (noteLenMs * srLast / 1000.0);
        if (target < 1000) target = 1000;
        short[] out = new short[target];
        int n = Math.min(pcm.length, target);
        System.arraycopy(pcm, 0, out, 0, n);
        int fadeOut = Math.min(n, srLast * 40 / 1000);
        for (int k = 0; k < fadeOut; k++) {
            int idx = n - 1 - k;
            out[idx] = (short) (out[idx] * ((double) k / fadeOut));
        }
        int fadeIn = Math.min(n, srLast * 4 / 1000);
        for (int k = 0; k < fadeIn; k++) {
            out[k] = (short) (out[k] * ((double) k / fadeIn));
        }
        if (voices[ni] != null) voices[ni].release();
        AudioTrack tr = new AudioTrack(AudioManager.STREAM_MUSIC, srLast,
                AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                target * 2, AudioTrack.MODE_STATIC);
        tr.write(out, 0, target);
        voices[ni] = tr;
    }

    private void finishPrep(boolean ok) {
        handler.removeCallbacks(watchdog);
        preparing = false;
        startBtn.setEnabled(true);
        if (ok) {
            lastKey = curKey;
            beginRun();
        } else {
            lastKey = "";
            startBtn.setText("Démarrer");
        }
    }

    private static int le16(byte[] d, int o) {
        return (d[o] & 0xff) | ((d[o + 1] & 0xff) << 8);
    }

    private static int le32(byte[] d, int o) {
        return (d[o] & 0xff) | ((d[o + 1] & 0xff) << 8) | ((d[o + 2] & 0xff) << 16) | ((d[o + 3] & 0xff) << 24);
    }

    private short[] readWav(File f) throws IOException {
        FileInputStream in = new FileInputStream(f);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] tmp = new byte[8192];
        int r;
        while ((r = in.read(tmp)) > 0) bo.write(tmp, 0, r);
        in.close();
        byte[] d = bo.toByteArray();
        if (d.length < 44) throw new IOException("wav");
        int ch = le16(d, 22);
        srLast = le32(d, 24);
        int bits = le16(d, 34);
        if (bits != 16 || ch < 1 || srLast < 4000) throw new IOException("format");
        int pos = 12, start = -1, end = d.length;
        while (pos + 8 <= d.length) {
            String id = new String(d, pos, 4, "US-ASCII");
            int size = le32(d, pos + 4);
            if (id.equals("data")) {
                start = pos + 8;
                if (size > 0 && start + size <= d.length) end = start + size;
                break;
            }
            if (size < 0 || size > d.length) break;
            pos += 8 + size + (size & 1);
        }
        if (start < 0) start = 44;
        int n = (end - start) / (2 * ch);
        if (n <= 0) throw new IOException("vide");
        short[] out = new short[n];
        for (int i = 0; i < n; i++) {
            int s = 0;
            for (int c = 0; c < ch; c++) {
                int p = start + (i * ch + c) * 2;
                s += (short) ((d[p] & 0xff) | (d[p + 1] << 8));
            }
            out[i] = (short) (s / ch);
        }
        return out;
    }

    private short[] trim(short[] pcm) {
        int n = pcm.length;
        int peak = 0;
        for (int i = 0; i < n; i++) peak = Math.max(peak, Math.abs(pcm[i]));
        int thr = Math.max(200, (int) (peak * 0.05));
        int first = 0;
        while (first < n && Math.abs(pcm[first]) < thr) first++;
        int last = n - 1;
        while (last > first && Math.abs(pcm[last]) < thr) last--;
        first = Math.max(0, first - srLast / 500);
        if (first >= last) return pcm;
        short[] out = new short[last - first + 1];
        System.arraycopy(pcm, first, out, 0, out.length);
        return out;
    }

    // ---------- Reste de l'appli ----------

    private void chooseFemaleVoice() {
        try {
            Voice best = null;
            int bestScore = 0;
            for (Voice v : tts.getVoices()) {
                if (!"fr".equals(v.getLocale().getLanguage())) continue;
                String name = v.getName().toLowerCase(Locale.ROOT);
                int score = 1;
                if (name.contains("female")) score = 10;
                else if (name.contains("male")) score = 0;
                else if (name.contains("-frc-") || name.contains("-vlf-") || name.contains("-fra-")) score = 5;
                if (v.isNetworkConnectionRequired()) score -= 1;
                if (score > bestScore) {
                    bestScore = score;
                    best = v;
                }
            }
            if (best != null) tts.setVoice(best);
        } catch (Exception ignored) {
        }
    }

    private List<String> chosenNotes() {
        List<String> l = new ArrayList<String>();
        for (int i = 0; i < NOTES.length; i++) if (selected[i]) l.add(NOTES[i]);
        return l;
    }

    private void refreshInfo() {
        infoView.setText("Mesure à " + temps + " temps • " + bpm + " BPM");
    }

    private void startPlay() {
        if (preparing) return;
        if (chosenNotes().isEmpty()) {
            Toast.makeText(this, "Choisis au moins une note dans Règle", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!ttsReady) {
            Toast.makeText(this, "La voix n'est pas encore prête, réessaie", Toast.LENGTH_SHORT).show();
            return;
        }
        noteLenMs = 60000.0 / bpm * notePct / 100.0;
        StringBuilder sel = new StringBuilder();
        for (boolean s : selected) sel.append(s ? '1' : '0');
        curKey = bpm + "|" + notePct + "|" + contrast + "|" + sel;
        String pk = bpm + "|" + notePct + "|" + timbre;
        if (curKey.equals(lastKey)) {
            if (!pk.equals(pianoKey)) {
                buildPianos((int) noteLenMs);
                pianoKey = pk;
            }
            beginRun();
            return;
        }
        pianoKey = pk;
        preparing = true;
        cancelPrep = false;
        startBtn.setText("Préparation de la voix…");
        startBtn.setEnabled(false);
        buildPianos((int) noteLenMs);
        List<Integer> l = new ArrayList<Integer>();
        for (int i = 0; i < NOTES.length; i++) if (selected[i]) l.add(i);
        prepList = new int[l.size()];
        for (int i = 0; i < prepList.length; i++) prepList[i] = l.get(i);
        prepPos = 0;
        handler.postDelayed(watchdog, 20000);
        stepPrepare();
    }

    private void beginRun() {
        running = true;
        beat = 0;
        noteIdx = 0;
        startBtn.setText("Arrêter");
        handler.post(tick);
    }

    private void stopPlay() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        for (int i = 0; i < 7; i++) {
            try {
                if (pianos[i] != null) pianos[i].stop();
                if (voices[i] != null) voices[i].stop();
            } catch (Exception ignored) {
            }
        }
        startBtn.setText("Démarrer");
        noteView.setText("—");
        refreshInfo();
    }

    private SeekBar addSlider(LinearLayout box, final String label, final int min, int max,
                              int value, final String unit) {
        final TextView tv = new TextView(this);
        tv.setTextSize(18);
        tv.setPadding(0, 30, 0, 0);
        tv.setText(label + " : " + value + unit);
        box.addView(tv);
        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(value - min);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                tv.setText(label + " : " + (p + min) + unit);
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        box.addView(sb);
        return sb;
    }

    private void showRegle() {
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40, 20, 40, 20);
        sv.addView(box);

        TextView t1 = new TextView(this);
        t1.setText("Temps par mesure");
        t1.setTextSize(18);
        box.addView(t1);

        final RadioGroup rg = new RadioGroup(this);
        rg.setOrientation(RadioGroup.HORIZONTAL);
        for (int i = 2; i <= 4; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(i + " temps  ");
            rb.setId(1000 + i);
            rg.addView(rb);
        }
        rg.check(1000 + temps);
        box.addView(rg);

        TextView t2 = new TextView(this);
        t2.setText("\nNotes à prononcer");
        t2.setTextSize(18);
        box.addView(t2);

        final CheckBox[] cbs = new CheckBox[NOTES.length];
        for (int i = 0; i < NOTES.length; i++) {
            cbs[i] = new CheckBox(this);
            cbs[i].setText(NOTES[i]);
            cbs[i].setTextSize(18);
            cbs[i].setChecked(selected[i]);
            box.addView(cbs[i]);
        }

        TextView t3 = new TextView(this);
        t3.setText("\nSon du piano");
        t3.setTextSize(18);
        box.addView(t3);

        final RadioGroup rgT = new RadioGroup(this);
        rgT.setOrientation(RadioGroup.VERTICAL);
        for (int i = 0; i < TIMBRES.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(TIMBRES[i]);
            rb.setTextSize(18);
            rb.setId(2000 + i);
            rgT.addView(rb);
        }
        rgT.check(2000 + timbre);
        box.addView(rgT);

        final SeekBar sBpm = addSlider(box, "Vitesse", 40, 160, bpm, " BPM");
        final SeekBar sNote = addSlider(box, "Durée tenue de la note (voix et piano)", 50, 100, notePct, " %");
        final SeekBar sVoiceVol = addSlider(box, "Volume de la voix", 0, 100, voiceVol, " %");
        final SeekBar sPianoVol = addSlider(box, "Volume du piano", 0, 100, pianoVol, " %");
        final SeekBar sContrast = addSlider(box, "Écart de hauteur de la voix entre les notes", 0, 200, contrast, " %");
        final SeekBar sOffset = addSlider(box, "Décalage voix / piano (moins = voix avant)", -300, 300, offsetMs, " ms");

        new AlertDialog.Builder(this)
                .setTitle("Règle")
                .setView(sv)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        int id = rg.getCheckedRadioButtonId();
                        if (id >= 1002 && id <= 1004) temps = id - 1000;
                        for (int i = 0; i < NOTES.length; i++) selected[i] = cbs[i].isChecked();
                        int tid = rgT.getCheckedRadioButtonId();
                        if (tid >= 2000 && tid < 2000 + TIMBRES.length) timbre = tid - 2000;
                        bpm = sBpm.getProgress() + 40;
                        notePct = sNote.getProgress() + 50;
                        voiceVol = sVoiceVol.getProgress();
                        pianoVol = sPianoVol.getProgress();
                        contrast = sContrast.getProgress();
                        offsetMs = sOffset.getProgress() - 300;
                        savePrefs();
                        refreshInfo();
                    }
                })
                .setNegativeButton("Annuler", null)
                .show();
    }

    private void savePrefs() {
        StringBuilder sel = new StringBuilder();
        for (boolean s : selected) sel.append(s ? '1' : '0');
        getSharedPreferences("reglage2", 0).edit()
                .putInt("temps", temps).putInt("bpm", bpm)
                .putInt("voiceVol", voiceVol).putInt("pianoVol", pianoVol)
                .putInt("contrast", contrast).putInt("notePct", notePct)
                .putInt("offsetMs", offsetMs).putInt("timbre", timbre).putString("sel", sel.toString())
                .apply();
    }

    private void loadPrefs() {
        SharedPreferences p = getSharedPreferences("reglage2", 0);
        temps = p.getInt("temps", temps);
        bpm = p.getInt("bpm", bpm);
        voiceVol = p.getInt("voiceVol", voiceVol);
        pianoVol = p.getInt("pianoVol", pianoVol);
        contrast = p.getInt("contrast", contrast);
        notePct = p.getInt("notePct", notePct);
        offsetMs = p.getInt("offsetMs", offsetMs);
        timbre = p.getInt("timbre", timbre);
        String sel = p.getString("sel", "");
        if (sel.length() == selected.length) {
            for (int i = 0; i < selected.length; i++) selected[i] = sel.charAt(i) == '1';
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (preparing) cancelPrep = true;
        if (running) stopPlay();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        for (int i = 0; i < 7; i++) {
            if (pianos[i] != null) pianos[i].release();
            if (voices[i] != null) voices[i].release();
        }
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
    }
}
