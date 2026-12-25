import com.panchito.utaumobile.core.*;
import java.io.*;
import java.nio.*;
import java.nio.file.*;

public class CoreTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("ok: " + what);
    }

    public static void main(String[] args) throws Exception {
        File dir = Files.createTempDirectory("voz").toFile();
        int n = 44100;
        ByteBuffer b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVEfmt ".getBytes()).putInt(16)
         .putShort((short) 1).putShort((short) 1).putInt(44100).putInt(88200)
         .putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(n * 2);
        for (int i = 0; i < n; i++) { // tono con armonicos a 220 Hz
            double p = 2 * Math.PI * 220 * i / 44100;
            b.putShort((short) (8000 * (Math.sin(p) + 0.5 * Math.sin(2 * p + 1))));
        }
        Files.write(new File(dir, "a.wav").toPath(), b.array());
        Files.write(new File(dir, "oto.ini").toPath(), "a.wav=,0,50,0,20,10\n".getBytes());

        Voicebank bank = Voicebank.load(dir);
        check(bank.find("a") != null, "oto.ini leido");

        Ust ust = Ust.parse("[#SETTING]\nTempo=120\n[#0000]\nLength=960\nLyric=a\nNoteNum=64\n"
                + "[#0001]\nLength=480\nLyric=zz\nNoteNum=60\n[#TRACKEND]\n");
        check(ust.notes.size() == 2, "ust leido");
        check(Ust.parse(ust.write()).notes.get(0).noteNum() == 64, "ust guardado y releido");

        Synth.Result r = Synth.render(ust, bank);
        check(r.missing.contains("zz"), "letra faltante avisada");
        int from = 22050, to = 35000, crossings = 0;
        double energy = 0;
        for (int i = from; i < to; i++) {
            if (r.pcm[i - 1] < 0 && r.pcm[i] >= 0) crossings++;
            energy += Math.abs(r.pcm[i]);
        }
        check(energy / (to - from) > 1000, "hay sonido");
        // periodo dominante por autocorrelacion: E4 = 329.6 Hz
        int best = 0; double top = 0;
        for (int lag = 100; lag < 180; lag++) {
            double s = 0;
            for (int i = from; i < to; i++) s += (double) r.pcm[i] * r.pcm[i + lag];
            if (s > top) { top = s; best = lag; }
        }
        double hz = 44100.0 / best;
        check(Math.abs(hz - 329.6) < 8, "tono correcto: " + hz + " Hz (cruces " + crossings + ")");
    }
}
