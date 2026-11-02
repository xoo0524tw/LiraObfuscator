package net.allenpixel.obfuscator.nativetool;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Resolve exact original identities through a Lira change log; never guess overloads. */
public final class Selection {
    public final Map<String, String> resolved = new LinkedHashMap<>();
    private static final Pattern CLASS = Pattern.compile("^Class: .*?([^\\s]+)\\s*(?:=>\\s*([^\\s]+)|$)");
    public static Selection read(Path list, Path mapping) throws Exception {
        Selection result = new Selection();
        List<String> requested = new ArrayList<>();
        for (String line : Files.readAllLines(list, StandardCharsets.UTF_8)) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            try { net.allenpixel.obfuscator.nativetool.contract.Policy.identity(line); }
            catch (IllegalArgumentException e) { throw rejected(line,"SELECTION_IDENTITY_INVALID",e.getMessage()); }
            if (requested.contains(line)) continue;   // exact duplicates are harmless — dedupe
            requested.add(line);
        }
        if (requested.isEmpty()) throw rejected("<selection>","SELECTION_EMPTY","Empty selection");
        if (mapping == null) {
            for (String s : requested) result.resolved.put(s, s);
            return result;
        }
        List<String> lines = Files.readAllLines(mapping, StandardCharsets.UTF_8);
        Map<String, String> classes = new HashMap<>();
        // Class headers contain modifiers before the original fully-qualified name.
        for (String line : lines) if (line.startsWith("Class: ")) {
            String[] halves = line.substring(7).replaceFirst("\\s+NameNotChanged.*$", "").split("\\s*=>\\s*", 2);
            String[] words = halves[0].trim().split("\\s+");
            String orig = words[words.length - 1];
            String dest = halves.length == 2 ? halves[1].trim().split("\\s+")[0] : orig;
            if (classes.put(orig, dest) != null) throw rejected(orig,"MAPPING_DUPLICATE_CLASS","Duplicate class mapping: " + orig);
        }
        String owner = null;
        boolean methods = false;
        for (String line : lines) {
            if (line.startsWith("Class: ")) { owner = null; methods = false; }
            if (line.startsWith("\tMethodsOf: ")) { owner = line.substring(12).trim(); methods = true; continue; }
            if (!methods || owner == null || !line.startsWith("\t\t") || line.contains("Manufactured:")) continue;
            String[] halves = line.trim().split("\\s*=>\\s*", 2);
            String left = halves[0];
            int open = left.indexOf('('), close = left.indexOf(')', open);
            if (open < 0 || close < 0) continue;
            String[] words = left.substring(0, open).trim().split("\\s+");
            if (words.length < 2) continue;
            String name = words[words.length - 1], ret = words[words.length - 2];
            String desc = "(";
            String args = left.substring(open + 1, close).trim();
            if (!args.isEmpty()) for (String a : args.split(",\\s*")) desc += descriptor(a);
            desc += ")" + descriptor(ret);
            String original = owner.replace('.', '/') + "#" + name + "#" + desc;
            if (!requested.contains(original)) continue;
            String newName = halves.length == 2 ? halves[1].substring(0, halves[1].indexOf('(')).trim() : name;
            String newOwner = classes.get(owner);
            if (newOwner == null) throw rejected(original,"MAPPING_MISSING_CLASS","Missing class mapping: " + owner);
            String mappedDesc = mapDescriptor(desc, classes);
            String dest = newOwner.replace('.', '/') + "#" + newName + "#" + mappedDesc;
            if (result.resolved.put(original, dest) != null) throw rejected(original,"MAPPING_AMBIGUOUS_METHOD","Ambiguous method: " + original);
        }
        for (String s : requested) if (!result.resolved.containsKey(s)) throw rejected(s,"SELECTION_UNMATCHED","Unmatched selection: " + s);
        if (new HashSet<>(result.resolved.values()).size() != requested.size()) throw rejected("<mapping>","MAPPING_NON_UNIQUE","Non-unique mapping");
        return result;
    }
    private static CapabilityRejected rejected(String identity,String code,String reason) {
        return new CapabilityRejected("selection","selection",identity,code,reason);
    }
    private static String descriptor(String type) {
        if (type.endsWith("[]")) return "[" + descriptor(type.substring(0, type.length()-2));
        String[] names = {"void","boolean","byte","char","short","int","long","float","double"};
        String codes = "VZBCSIJFD";
        for (int i=0;i<names.length;i++) if (type.equals(names[i])) return "" + codes.charAt(i);
        return "L" + type.replace('.', '/') + ";";
    }
    private static String mapDescriptor(String desc, Map<String,String> classes) {
        Matcher m = Pattern.compile("L([^;]+);").matcher(desc);
        StringBuffer b = new StringBuffer();
        while(m.find()) {
            String n = m.group(1).replace('/', '.');
            m.appendReplacement(b, Matcher.quoteReplacement("L" + classes.getOrDefault(n,n).replace('.', '/') + ";"));
        }
        m.appendTail(b); return b.toString();
    }
}
