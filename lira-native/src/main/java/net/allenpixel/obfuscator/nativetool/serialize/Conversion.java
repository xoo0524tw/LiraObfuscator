package net.allenpixel.obfuscator.nativetool.serialize;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Shared state of one conversion run: pools are global (dedup across classes);
 *  each Serializer instance holds one CLASS's remap table (per-class cp index spaces). */
public final class Conversion {
    public final StrTab str = new StrTab();
    public final List<Integer> ints = new ArrayList<>();
    public final List<Long> longs = new ArrayList<>();
    public final List<Integer> floats = new ArrayList<>();   // raw bits
    public final List<Long> doubles = new ArrayList<>();     // raw bits
    public final List<Integer> strings = new ArrayList<>();  // StrTab indices
    public final List<Integer> classes = new ArrayList<>();  // StrTab indices
    public final List<Serializer.MethodRef> methods = new ArrayList<>();
    public final List<Serializer.FieldRef> fields = new ArrayList<>();
    public final List<Integer[]> exceptions = new ArrayList<>(); // {start,end,handler,clsStr-or--1}
    public final List<byte[]> codeBlobs = new ArrayList<>();
    public final List<Integer[]> methodDefs = new ArrayList<>(); // {clsStr,nameStr,descStr,isStatic,codeBlobIdx,codeLen,maxStack,maxLocals,excOff,excCount}
    public final List<Integer> remaps = new ArrayList<>();       // concatenated per-class arrays

    /** Deduplicated string table (modified UTF-8). */
    public static final class StrTab {
        public final List<byte[]> strings = new ArrayList<>();
        private final Map<String, Integer> byKey = new LinkedHashMap<>();
        public int add(byte[] utf8) {
            String key = Arrays.toString(utf8);
            Integer at = byKey.get(key);
            if (at != null) return at;
            strings.add(utf8);
            byKey.put(key, strings.size() - 1);
            return strings.size() - 1;
        }
    }
}
