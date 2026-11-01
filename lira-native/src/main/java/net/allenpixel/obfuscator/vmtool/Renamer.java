package net.allenpixel.obfuscator.vmtool;

import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.ClassReader;
import net.allenpixel.obfuscator.nativetool.classfile.ClassWriter;
import net.allenpixel.obfuscator.nativetool.classfile.Cp;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Randomizes the runtime classes' package and class names per build, keeping every
 *  internal reference consistent. Utf8 payloads are rewritten through a byte-exact
 *  latin-1 roundtrip so non-class content is untouched. */
public final class Renamer {
    private final Map<String, String> map = new LinkedHashMap<>();
    /** map's entries ordered by descending source length. rewrite is a plain substring
     *  replacement over whole Utf8 payloads, and runtime names share prefixes (Frame,
     *  FrameArena, Frames), so a shorter key applied first would eat the head of a longer
     *  one: FrameArena renamed to "<frame>Arena" while its jar entry stayed at the
     *  unrenamed net/allenpixel/obfuscator/vmrt/FrameArena. Every injected class must appear in the
     *  list below; RuntimeInjectionCheck fails the build otherwise. */
    private final String[][] ordered;
    public final String pkg;

    public Renamer(Random rnd) {
        StringBuilder p = new StringBuilder();
        for (int i = 0; i < 2; i++) {
            if (i > 0) p.append('/');
            p.append(randIdent(rnd, 2, 6, true));
        }
        pkg = p.toString();
        for (String cls : new String[]{"Isa", "Pool", "Frame", "VM", "Context", "FrameArena", "Frames",
                "RuntimeAbi", "SiteSpec", "AdapterEntry", "ProgramState"}) {
            map.put("net/allenpixel/obfuscator/vmrt/" + cls, pkg + "/" + randIdent(rnd, 3, 8, false));
        }
        List<String[]> rows = new ArrayList<>();
        for (Map.Entry<String, String> e : map.entrySet()) rows.add(new String[]{e.getKey(), e.getValue()});
        rows.sort((x, y) -> y[0].length() - x[0].length());
        ordered = rows.toArray(new String[0][]);
    }

    public String name(String internal) {
        String n = map.get(internal);
        if (n == null) for (Map.Entry<String, String> e : map.entrySet())
            if (internal.startsWith(e.getKey() + "$")) return e.getValue() + internal.substring(e.getKey().length());
        return n != null ? n : internal;
    }

    public byte[] rename(byte[] clsBytes) {
        ClassFile cf = ClassReader.parse(clsBytes);
        for (Cp e : cf.cp) {
            if (e != null && e.tag == Cp.UTF8) e.utf = rewrite(e.utf);
        }
        return ClassWriter.write(cf);
    }

    private byte[] rewrite(byte[] utf) {
        String s = new String(utf, StandardCharsets.ISO_8859_1);
        boolean changed = false;
        for (String[] kv : ordered) {
            if (s.contains(kv[0])) { s = s.replace(kv[0], kv[1]); changed = true; }
        }
        return changed ? s.getBytes(StandardCharsets.ISO_8859_1) : utf;
    }

    private static String randIdent(Random rnd, int min, int max, boolean lowerFirst) {
        int len = min + rnd.nextInt(max - min + 1);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < len; i++) {
            int c = rnd.nextInt(62);
            char ch = c < 26 ? (char) ('a' + c) : c < 52 ? (char) ('A' + c - 26) : (char) ('0' + c - 52);
            if (i == 0 && (lowerFirst || ch >= '0' && ch <= '9')) ch = (char) ('a' + rnd.nextInt(26));
            b.append(ch);
        }
        return b.toString();
    }
}
