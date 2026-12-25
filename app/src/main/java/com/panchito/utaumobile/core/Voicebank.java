package com.panchito.utaumobile.core;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

/** Lee todos los oto.ini de una carpeta (y subcarpetas). */
public final class Voicebank {
    public static final class Entry {
        public File file;
        /** Milisegundos, tal como estan en oto.ini. */
        public double offset, consonant, cutoff, preutterance, overlap;
    }

    private final Map<String, Entry> aliases = new HashMap<>();
    private final Map<String, Entry> names = new HashMap<>();

    public static Voicebank load(File root) throws IOException {
        Voicebank v = new Voicebank();
        v.scan(root, 0);
        return v;
    }

    private void scan(File dir, int depth) throws IOException {
        File[] files = dir.listFiles();
        if (files == null || depth > 6) return;
        java.util.Arrays.sort(files);
        for (File f : files) {
            if (f.isDirectory()) scan(f, depth + 1);
            else if (f.getName().equalsIgnoreCase("oto.ini")) readOto(f);
            else if (f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".wav")) {
                Entry e = new Entry();
                e.file = f;
                names.putIfAbsent(f.getName().substring(0, f.getName().length() - 4), e);
            }
        }
    }

    private void readOto(File oto) throws IOException {
        for (String line : Text.decode(Files.readAllBytes(oto.toPath())).split("\r\n|\r|\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String wavName = line.substring(0, eq);
            String[] p = line.substring(eq + 1).split(",", -1);
            Entry e = new Entry();
            e.file = new File(oto.getParentFile(), wavName);
            if (!e.file.isFile()) continue;
            e.offset = value(p, 1);
            e.consonant = value(p, 2);
            e.cutoff = value(p, 3);
            e.preutterance = value(p, 4);
            e.overlap = value(p, 5);
            String alias = p[0].isEmpty() ? wavName.replaceAll("(?i)\\.wav$", "") : p[0];
            aliases.putIfAbsent(alias, e);
        }
    }

    private static double value(String[] p, int i) {
        return i < p.length ? Ust.number(p[i], 0) : 0;
    }

    public Entry find(String lyric) {
        Entry e = aliases.get(lyric);
        if (e == null) e = aliases.get("- " + lyric);
        return e != null ? e : names.get(lyric);
    }

    public int size() { return aliases.isEmpty() ? names.size() : aliases.size(); }
}
