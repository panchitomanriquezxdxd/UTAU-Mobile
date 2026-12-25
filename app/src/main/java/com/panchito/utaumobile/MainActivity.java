package com.panchito.utaumobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.Toast;

import com.panchito.utaumobile.core.Synth;
import com.panchito.utaumobile.core.Ust;
import com.panchito.utaumobile.core.Text;
import com.panchito.utaumobile.core.Voicebank;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class MainActivity extends Activity {
    private static final int OPEN_UST = 1, OPEN_VOICE = 2, SAVE_UST = 3;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Ust ust = new Ust();
    private Voicebank bank;
    private PianoRollView roll;
    private AudioTrack track;
    private boolean busy;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        LinearLayout bar = new LinearLayout(this);
        add(bar, "Voz (ZIP)", () -> pick(Intent.ACTION_OPEN_DOCUMENT, OPEN_VOICE));
        add(bar, "Abrir UST", () -> pick(Intent.ACTION_OPEN_DOCUMENT, OPEN_UST));
        add(bar, "Guardar", () -> pick(Intent.ACTION_CREATE_DOCUMENT, SAVE_UST));
        add(bar, "▶", this::play);
        add(bar, "■", this::stop);
        add(bar, "+ Nota", this::addNote);
        add(bar, "Borrar", this::removeNote);
        add(bar, "▲", () -> transpose(1));
        add(bar, "▼", () -> transpose(-1));
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.addView(bar);
        root.addView(scroller);
        roll = new PianoRollView(this, this::editLyric);
        root.addView(roll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        roll.setUst(ust);

        File saved = voiceDir();
        if (saved.isDirectory()) run(() -> {
            Voicebank v = Voicebank.load(saved);
            runOnUiThread(() -> bank = v);
        });
    }

    private void add(LinearLayout bar, String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(v -> action.run());
        bar.addView(b);
    }

    private interface Task { void run() throws Exception; }

    private void run(Task task) {
        worker.execute(() -> {
            try { task.run(); }
            catch (Exception | OutOfMemoryError e) { toast("Error: " + e.getMessage()); }
            finally { runOnUiThread(() -> busy = false); }
        });
    }

    private void toast(String message) {
        runOnUiThread(() -> Toast.makeText(this, message, Toast.LENGTH_LONG).show());
    }

    private void pick(String action, int code) {
        Intent i = new Intent(action).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        if (code == SAVE_UST) i.putExtra(Intent.EXTRA_TITLE, "proyecto.ust");
        startActivityForResult(i, code);
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (code == OPEN_UST) run(() -> {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                Ust loaded = Ust.parse(Text.decode(readAll(in)));
                runOnUiThread(() -> { ust = loaded; roll.setUst(ust); });
            }
        });
        else if (code == SAVE_UST) {
            byte[] bytes = ust.write().getBytes(StandardCharsets.UTF_8);
            run(() -> {
                try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    out.write(bytes);
                    toast("Guardado");
                }
            });
        } else if (code == OPEN_VOICE) {
            stop();
            toast("Importando voz…");
            run(() -> importVoice(uri));
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[65536];
        for (int n; (n = in.read(buffer)) > 0; ) {
            out.write(buffer, 0, n);
            if (out.size() > 20_000_000) throw new IOException("Archivo demasiado grande");
        }
        return out.toByteArray();
    }

    private File voiceDir() { return new File(getFilesDir(), "voz"); }

    private void importVoice(Uri uri) throws Exception {
        File temp = new File(getFilesDir(), "voz_nueva");
        delete(temp);
        String root = temp.getCanonicalPath() + File.separator;
        long total = 0;
        try (InputStream in = getContentResolver().openInputStream(uri);
             // los ZIP japoneses guardan los nombres en Shift_JIS
             ZipInputStream zip = new ZipInputStream(in, Charset.forName("Shift_JIS"))) {
            byte[] buffer = new byte[65536];
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                File out = new File(temp, e.getName());
                if (!out.getCanonicalPath().startsWith(root)) continue; // ruta peligrosa
                if (e.isDirectory()) continue;
                out.getParentFile().mkdirs();
                try (OutputStream o = new FileOutputStream(out)) {
                    for (int n; (n = zip.read(buffer)) > 0; ) {
                        total += n;
                        if (total > 1_000_000_000L) throw new IOException("Voz demasiado grande");
                        o.write(buffer, 0, n);
                    }
                }
            }
        }
        Voicebank check = Voicebank.load(temp);
        if (check.size() == 0) throw new IOException("El ZIP no tiene voces (oto.ini o .wav)");
        delete(voiceDir());
        if (!temp.renameTo(voiceDir())) throw new IOException("No se pudo instalar la voz");
        Voicebank loaded = Voicebank.load(voiceDir());
        runOnUiThread(() -> bank = loaded);
        toast("Voz lista: " + loaded.size() + " sonidos");
    }

    private static void delete(File f) {
        File[] children = f.listFiles();
        if (children != null) for (File c : children) delete(c);
        f.delete();
    }

    private void play() {
        if (bank == null) { toast("Primero importa una voz en ZIP"); return; }
        if (busy) return;
        busy = true;
        stop();
        Ust copy = Ust.parse(ust.write());
        Voicebank voice = bank;
        run(() -> {
            Synth.Result r = Synth.render(copy, voice);
            if (!r.missing.isEmpty()) toast("La voz no tiene: " + r.missing);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                stop();
                track = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA).build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setSampleRate(Synth.RATE)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .setBufferSizeInBytes(r.pcm.length * 2)
                        .build();
                track.write(r.pcm, 0, r.pcm.length);
                track.play();
            });
        });
    }

    private void stop() {
        if (track != null) {
            track.release();
            track = null;
        }
    }

    private void addNote() {
        int at = roll.selected < 0 ? ust.notes.size() : roll.selected + 1;
        int pitch = at > 0 ? ust.notes.get(at - 1).noteNum() : 60;
        ust.notes.add(at, new Ust.Note(480, "a", pitch));
        roll.selected = at;
        roll.invalidate();
    }

    private void removeNote() {
        if (roll.selected < 0 || roll.selected >= ust.notes.size()) return;
        ust.notes.remove(roll.selected);
        roll.selected = -1;
        roll.invalidate();
    }

    private void transpose(int semitones) {
        if (roll.selected < 0 || roll.selected >= ust.notes.size()) return;
        Ust.Note n = ust.notes.get(roll.selected);
        n.props.put("NoteNum", String.valueOf(Math.max(24, Math.min(107, n.noteNum() + semitones))));
        roll.invalidate();
    }

    private void editLyric(int index) {
        Ust.Note n = ust.notes.get(index);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        EditText lyric = new EditText(this);
        lyric.setSingleLine();
        lyric.setText(n.lyric());
        lyric.setHint("Letra (R = silencio)");
        EditText length = new EditText(this);
        length.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        length.setText(String.valueOf(n.length()));
        length.setHint("Duración (480 = negra)");
        box.addView(lyric);
        box.addView(length);
        new AlertDialog.Builder(this).setTitle("Nota").setView(box)
                .setPositiveButton("OK", (d, w) -> {
                    n.props.put("Lyric", lyric.getText().toString().trim());
                    try {
                        int ticks = Integer.parseInt(length.getText().toString());
                        n.props.put("Length", String.valueOf(Math.max(15, Math.min(7680, ticks))));
                    } catch (NumberFormatException ignored) {}
                    roll.invalidate();
                })
                .setNegativeButton("Cancelar", null).show();
    }

    @Override protected void onStop() {
        super.onStop();
        stop();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        worker.shutdown();
    }
}
