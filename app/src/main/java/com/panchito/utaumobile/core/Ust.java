package com.panchito.utaumobile.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Proyecto .ust. Conserva las claves que la app todavia no usa. */
public final class Ust {
    public static final class Note {
        public final Map<String, String> props = new LinkedHashMap<>();

        public Note() {}
        public Note(int length, String lyric, int noteNum) {
            props.put("Length", String.valueOf(length));
            props.put("Lyric", lyric);
            props.put("NoteNum", String.valueOf(noteNum));
        }
        public int length() { return Math.max(0, (int) number(props.get("Length"), 480)); }
        public int noteNum() { return (int) number(props.get("NoteNum"), 60); }
        public String lyric() { String l = props.get("Lyric"); return l == null ? "R" : l; }
        public boolean isRest() { String l = lyric().trim(); return l.isEmpty() || l.equalsIgnoreCase("R"); }
    }

    public final Map<String, String> settings = new LinkedHashMap<>();
    public final List<Note> notes = new ArrayList<>();

    static double number(String s, double fallback) {
        if (s == null) return fallback;
        try { return Double.parseDouble(s.trim().replace(',', '.')); }
        catch (NumberFormatException e) { return fallback; }
    }

    public double tempo() {
        double t = number(settings.get("Tempo"), 120);
        return t > 0 ? t : 120;
    }

    public static Ust parse(String text) {
        Ust ust = new Ust();
        Map<String, String> target = null;
        for (String raw : text.split("\r\n|\r|\n")) {
            String line = raw.trim();
            if (line.startsWith("[#")) {
                if (line.equals("[#SETTING]")) target = ust.settings;
                else if (line.matches("\\[#\\d+\\]")) {
                    Note n = new Note();
                    ust.notes.add(n);
                    target = n.props;
                } else target = null;
            } else if (target != null) {
                int eq = line.indexOf('=');
                if (eq > 0) target.put(line.substring(0, eq), line.substring(eq + 1));
            }
        }
        return ust;
    }

    public String write() {
        StringBuilder b = new StringBuilder("[#VERSION]\r\nUST Version1.2\r\nCharset=UTF-8\r\n[#SETTING]\r\n");
        if (!settings.containsKey("Tempo")) b.append("Tempo=120\r\n");
        for (Map.Entry<String, String> e : settings.entrySet())
            b.append(e.getKey()).append('=').append(e.getValue()).append("\r\n");
        for (int i = 0; i < notes.size(); i++) {
            b.append(String.format(java.util.Locale.ROOT, "[#%04d]\r\n", i));
            for (Map.Entry<String, String> e : notes.get(i).props.entrySet())
                b.append(e.getKey()).append('=').append(e.getValue()).append("\r\n");
        }
        return b.append("[#TRACKEND]\r\n").toString();
    }
}
