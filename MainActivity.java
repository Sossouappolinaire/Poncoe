package com.solfege.mesure;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final String[] NOTES = {"do", "ré", "mi", "fa", "sol", "la", "ti"};

    private TextToSpeech tts;
    private boolean ttsReady = false;

    private final boolean[] selected = {true, true, true, true, true, true, true};
    private int temps = 4;
    private int bpm = 60;

    private boolean running = false;
    private int beat = 0;
    private int noteIdx = 0;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView noteView, infoView;
    private Button startBtn;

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
            noteView.setText(n);
            infoView.setText("Temps " + (beat + 1) + " / " + temps);
            if (ttsReady) {
                tts.setPitch(beat == 0 ? 1.25f : 1.0f);
                tts.speak(n, TextToSpeech.QUEUE_FLUSH, null, "n" + noteIdx);
            }
            noteIdx++;
            beat++;
            if (beat >= temps) beat = 0;
            handler.postDelayed(this, 60000L / bpm);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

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
                tts.setSpeechRate(1.1f);
                ttsReady = true;
            }
        });
    }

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
        if (chosenNotes().isEmpty()) {
            Toast.makeText(this, "Choisis au moins une note dans Règle", Toast.LENGTH_SHORT).show();
            return;
        }
        running = true;
        beat = 0;
        noteIdx = 0;
        startBtn.setText("Arrêter");
        handler.post(tick);
    }

    private void stopPlay() {
        running = false;
        handler.removeCallbacks(tick);
        if (tts != null) tts.stop();
        startBtn.setText("Démarrer");
        noteView.setText("—");
        refreshInfo();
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

        final TextView t3 = new TextView(this);
        t3.setTextSize(18);
        t3.setText("\nVitesse : " + bpm + " BPM");
        box.addView(t3);

        final SeekBar sb = new SeekBar(this);
        sb.setMax(120);
        sb.setProgress(bpm - 40);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                t3.setText("\nVitesse : " + (p + 40) + " BPM");
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        box.addView(sb);

        new AlertDialog.Builder(this)
                .setTitle("Règle")
                .setView(sv)
                .setPositiveButton("OK", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        int id = rg.getCheckedRadioButtonId();
                        if (id >= 1002 && id <= 1004) temps = id - 1000;
                        for (int i = 0; i < NOTES.length; i++) selected[i] = cbs[i].isChecked();
                        bpm = sb.getProgress() + 40;
                        refreshInfo();
                    }
                })
                .setNegativeButton("Annuler", null)
                .show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (running) stopPlay();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(tick);
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
    }
}
