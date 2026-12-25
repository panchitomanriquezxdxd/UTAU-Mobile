package com.panchito.utaumobile.core;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/** Los archivos de UTAU suelen venir en Shift_JIS; algunos nuevos usan UTF-8. */
public final class Text {
    public static String decode(byte[] data) {
        try {
            String s = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
            return s.startsWith("\uFEFF") ? s.substring(1) : s;
        } catch (CharacterCodingException e) {
            return new String(data, Charset.forName("Shift_JIS"));
        }
    }
}
