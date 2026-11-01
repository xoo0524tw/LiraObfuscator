package net.allenpixel.obfuscator.nativetool.classfile;

import java.util.Arrays;

/** Constant pool entry. Raw Utf8 bytes are preserved verbatim for byte-exact roundtrips. */
public final class Cp {
    public static final int UTF8 = 1, INT = 3, FLOAT = 4, LONG = 5, DOUBLE = 6,
            CLASS = 7, STRING = 8, FIELDREF = 9, METHODREF = 10, IFACEMETHODREF = 11,
            NAMEANDTYPE = 12, METHODHANDLE = 15, METHODTYPE = 16, DYNAMIC = 17,
            INVOKEDYNAMIC = 18, MODULE = 19, PACKAGE = 20;

    public int tag;
    public int i1, i2;          // generic refs
    public long bits;           // INT/FLOAT/LONG/DOUBLE payload bits
    public byte[] utf;          // UTF8 payload (modified UTF-8, raw)

    public static Cp utf8(byte[] raw) { Cp c = new Cp(); c.tag = UTF8; c.utf = raw; return c; }
    public static Cp num(int tag, long bits) { Cp c = new Cp(); c.tag = tag; c.bits = bits; return c; }
    public static Cp ref(int tag, int a, int b) { Cp c = new Cp(); c.tag = tag; c.i1 = a; c.i2 = b; return c; }

    public boolean sameContentAs(Cp o) {
        if (tag != o.tag) return false;
        switch (tag) {
            case UTF8: return Arrays.equals(utf, o.utf);
            case INT: case FLOAT: case LONG: case DOUBLE: return bits == o.bits;
            default: return i1 == o.i1 && i2 == o.i2;
        }
    }

    /** Decodes modified UTF-8 for name-comparison use (lossy for exotic chars; never used for roundtrip). */
    public String utf8Text() {
        byte[] b = utf;
        StringBuilder sb = new StringBuilder(b.length);
        for (int i = 0; i < b.length; ) {
            int c = b[i] & 0xFF;
            if (c < 0x80) { if (c == 0) sb.append('\0'); else sb.append((char) c); i++; }
            else if ((c & 0xE0) == 0xC0) { sb.append((char) (((c & 0x1F) << 6) | (b[i+1] & 0x3F))); i += 2; }
            else if ((c & 0xF0) == 0xE0) { sb.append((char) (((c & 0x0F) << 12) | ((b[i+1] & 0x3F) << 6) | (b[i+2] & 0x3F))); i += 3; }
            else { sb.append('?'); i++; }
        }
        return sb.toString();
    }

    public static byte[] stringToModifiedUtf8(String s) {
        int n = s.length(), out = 0;
        for (int i = 0; i < n; i++) { int c = s.charAt(i); out += (c >= 1 && c <= 0x7F) ? 1 : (c <= 0x7FF ? 2 : 3); }
        byte[] r = new byte[out]; int p = 0;
        for (int i = 0; i < n; i++) {
            int c = s.charAt(i);
            if (c >= 1 && c <= 0x7F) r[p++] = (byte) c;
            else if (c <= 0x7FF) { r[p++] = (byte) (0xC0 | (c >> 6)); r[p++] = (byte) (0x80 | (c & 0x3F)); }
            else { r[p++] = (byte) (0xE0 | (c >> 12)); r[p++] = (byte) (0x80 | ((c >> 6) & 0x3F)); r[p++] = (byte) (0x80 | (c & 0x3F)); }
        }
        return r;
    }
}
