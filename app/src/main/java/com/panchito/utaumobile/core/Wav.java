package com.panchito.utaumobile.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Lectura de WAV PCM (8/16/24/32 bits), mezclado a mono. */
public final class Wav {
    public final float[] samples;
    public final int rate;

    public Wav(float[] samples, int rate) { this.samples = samples; this.rate = rate; }

    public static Wav read(byte[] data) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        if (data.length < 12 || b.getInt(0) != 0x46464952 || b.getInt(8) != 0x45564157)
            throw new IOException("No es un WAV");
        int pos = 12, channels = 1, rate = 44100, bits = 16, format = 1;
        while (pos + 8 <= data.length) {
            int id = b.getInt(pos), size = b.getInt(pos + 4), body = pos + 8;
            if (size < 0) break;
            if (id == 0x20746d66 && body + 16 <= data.length) {          // "fmt "
                format = b.getShort(body) & 0xffff;
                channels = b.getShort(body + 2);
                rate = b.getInt(body + 4);
                bits = b.getShort(body + 14);
            } else if (id == 0x61746164) {                               // "data"
                if (format != 1 && format != 0xfffe || channels < 1 || rate < 1
                        || bits < 8 || bits > 32 || bits % 8 != 0)
                    throw new IOException("WAV no compatible");
                int bytes = bits / 8, frames = Math.min(size, data.length - body) / (bytes * channels);
                float[] out = new float[frames];
                for (int i = 0; i < frames; i++) {
                    float sum = 0;
                    for (int c = 0; c < channels; c++) {
                        int p = body + (i * channels + c) * bytes, v = 0;
                        for (int k = 0; k < bytes; k++) v |= (data[p + k] & 0xff) << (8 * k);
                        if (bits == 8) sum += (v - 128) / 128f;
                        else sum += (v << (32 - bits)) / 2147483648f;
                    }
                    out[i] = sum / channels;
                }
                return new Wav(out, rate);
            }
            long next = (long) body + size + (size & 1);
            if (next > data.length) break;
            pos = (int) next;
        }
        throw new IOException("WAV sin datos");
    }
}
