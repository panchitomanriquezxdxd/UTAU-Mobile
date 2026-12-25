package com.panchito.utaumobile.core;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Motor propio: cambia el tono con TD-PSOLA y une las notas con fundidos. */
public final class Synth {
    public static final int RATE = 44100;
    private static final int MAX_SECONDS = 600;

    public static final class Result {
        public short[] pcm;
        /** Letras que no existen en el voicebank. */
        public final Set<String> missing = new LinkedHashSet<>();
    }

    private static final class Source {
        float[] x;
        int period; // 0 = no se detecto tono
    }

    public static Result render(Ust ust, Voicebank bank) throws IOException {
        double tempo = ust.tempo(), total = 0;
        double[] start = new double[ust.notes.size()], length = new double[ust.notes.size()];
        for (int i = 0; i < ust.notes.size(); i++) {
            Ust.Note n = ust.notes.get(i);
            double t = Ust.number(n.props.get("Tempo"), tempo);
            if (t > 0) tempo = t;
            start[i] = total;
            length[i] = n.length() / 480.0 * 60.0 / tempo;
            total += length[i];
        }
        if (total > MAX_SECONDS) throw new IOException("El proyecto dura mas de 10 minutos");

        float[] mix = new float[(int) (total * RATE) + RATE];
        Result result = new Result();
        Map<Voicebank.Entry, Source> cache = new HashMap<>();
        for (int i = 0; i < ust.notes.size(); i++) {
            Ust.Note note = ust.notes.get(i);
            if (note.isRest()) continue;
            Voicebank.Entry e = bank.find(note.lyric());
            if (e == null) { result.missing.add(note.lyric()); continue; }
            Source src = cache.get(e);
            if (src == null) cache.put(e, src = load(e));

            double pre = Math.max(0, e.preutterance / 1000.0);
            double fadeOut = 0.015;
            if (i + 1 < ust.notes.size() && !ust.notes.get(i + 1).isRest()) {
                Voicebank.Entry next = bank.find(ust.notes.get(i + 1).lyric());
                // la nota siguiente empieza antes de su posicion: recortar esta
                if (next != null) fadeOut = Math.max(0.015, next.overlap / 1000.0);
            }
            double end = start[i] + length[i];
            if (i + 1 < ust.notes.size() && !ust.notes.get(i + 1).isRest()) {
                Voicebank.Entry next = bank.find(ust.notes.get(i + 1).lyric());
                if (next != null) end += (next.overlap - next.preutterance) / 1000.0;
            }
            double begin = start[i] - pre;
            int len = (int) ((end - begin) * RATE);
            if (len <= 0) continue;

            double hz = 440.0 * Math.pow(2, (note.noteNum() - 69) / 12.0);
            float[] y = stretch(src, len, (int) (e.consonant / 1000.0 * RATE), RATE / hz);
            fade(y, (int) (Math.max(0.005, e.overlap / 1000.0) * RATE), (int) (fadeOut * RATE));
            float gain = (float) Math.max(0, Math.min(2, Ust.number(note.props.get("Intensity"), 100) / 100.0));
            int at = (int) (begin * RATE);
            for (int k = Math.max(0, -at); k < y.length && at + k < mix.length; k++)
                mix[at + k] += y[k] * gain;
        }

        float peak = 0;
        for (float v : mix) peak = Math.max(peak, Math.abs(v));
        float scale = peak > 0.95f ? 0.95f / peak : 1f;
        result.pcm = new short[mix.length];
        for (int k = 0; k < mix.length; k++) result.pcm[k] = (short) (mix[k] * scale * 32767);
        return result;
    }

    private static Source load(Voicebank.Entry e) throws IOException {
        Wav wav = Wav.read(Files.readAllBytes(e.file.toPath()));
        float[] all = wav.rate == RATE ? wav.samples : resample(wav.samples, wav.rate);
        int from = clamp((int) (e.offset / 1000.0 * RATE), 0, all.length);
        int to = e.cutoff < 0
                ? from + (int) (-e.cutoff / 1000.0 * RATE)
                : all.length - (int) (e.cutoff / 1000.0 * RATE);
        to = clamp(to, from, all.length);
        Source s = new Source();
        s.x = java.util.Arrays.copyOfRange(all, from, to);
        int vowel = clamp((int) (e.consonant / 1000.0 * RATE), 0, s.x.length);
        s.period = detectPeriod(s.x, vowel + (s.x.length - vowel) / 3);
        return s;
    }

    private static float[] resample(float[] x, int from) {
        float[] y = new float[(int) ((long) x.length * RATE / from)];
        for (int i = 0; i < y.length; i++) {
            double p = (double) i * from / RATE;
            int a = (int) p, b = Math.min(a + 1, x.length - 1);
            y[i] = (float) (x[a] + (x[b] - x[a]) * (p - a));
        }
        return y;
    }

    static double correlation(float[] x, int at, int lag, int window) {
        double ab = 0, aa = 0, bb = 0;
        for (int i = at; i < at + window && i + lag < x.length; i++) {
            ab += x[i] * x[i + lag];
            aa += x[i] * x[i];
            bb += x[i + lag] * x[i + lag];
        }
        return aa > 0 && bb > 0 ? ab / Math.sqrt(aa * bb) : 0;
    }

    /** Periodo en muestras, entre 70 y 800 Hz. */
    static int detectPeriod(float[] x, int at) {
        int min = RATE / 800, max = RATE / 70;
        at = clamp(at, 0, Math.max(0, x.length - 2048 - max));
        double[] c = new double[max + 1];
        double best = 0;
        for (int lag = min; lag <= max; lag++) {
            c[lag] = correlation(x, at, lag, 2048);
            best = Math.max(best, c[lag]);
        }
        if (best < 0.5) return 0;
        // el primer pico cercano al maximo evita caer una octava abajo
        for (int lag = min + 1; lag < max; lag++)
            if (c[lag] >= best * 0.9 && c[lag] >= c[lag - 1] && c[lag] >= c[lag + 1]) return lag;
        return 0;
    }

    private static float[] stretch(Source s, int len, int fixed, double targetPeriod) {
        float[] y = new float[len];
        float[] x = s.x;
        if (x.length < 2) return y;
        fixed = clamp(fixed, 0, x.length - 1);
        int loop = x.length - fixed;
        double t = 0;
        while (t < len) {
            int pos = (int) t;
            if (pos >= fixed) {            // la vocal se repite ida y vuelta
                int m = (pos - fixed) % (2 * loop);
                pos = fixed + (m < loop ? m : 2 * loop - 1 - m);
            }
            boolean voiced = s.period > 0 && correlation(x, Math.max(0, pos - s.period), s.period, s.period * 2) > 0.4;
            int half = voiced ? s.period : 256;
            int center = voiced ? mark(x, pos, s.period) : pos;
            int out = (int) t;
            for (int k = -half; k < half; k++) {
                int i = center + k, o = out + k;
                if (i < 0 || i >= x.length || o < 0 || o >= len) continue;
                y[o] += x[i] * (float) (0.5 + 0.5 * Math.cos(Math.PI * k / half));
            }
            t += voiced ? targetPeriod : half;
        }
        return y;
    }

    /** Marca de tono: el maximo del periodo que contiene a pos (rejilla estable). */
    private static int mark(float[] x, int pos, int period) {
        int from = pos / period * period, best = Math.min(from, x.length - 1);
        for (int i = from; i < from + period && i < x.length; i++) if (x[i] > x[best]) best = i;
        return best;
    }

    private static void fade(float[] y, int in, int out) {
        in = Math.min(in, y.length);
        out = Math.min(out, y.length);
        for (int i = 0; i < in; i++) y[i] *= (float) i / in;
        for (int i = 0; i < out; i++) y[y.length - 1 - i] *= (float) i / out;
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
