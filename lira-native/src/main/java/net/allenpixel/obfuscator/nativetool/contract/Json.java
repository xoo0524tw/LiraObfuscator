package net.allenpixel.obfuscator.nativetool.contract;

import java.nio.file.*;
import java.io.IOException;
import java.util.*;

/** Small strict JSON codec for versioned contracts; duplicate keys are errors. */
public final class Json {
    private final String text;
    private int pos;
    private Json(String text) { this.text = text; }
    public static Object read(Path path) throws IOException {
        if (Files.size(path) > 1024 * 1024) throw new IllegalArgumentException("Contract exceeds 1 MiB");
        return parse(Files.readString(path));
    }
    public static Object parse(String text) {
        Json parser = new Json(text);
        Object value = parser.value(0);
        parser.space();
        if (parser.pos != text.length()) throw parser.bad("trailing input");
        return value;
    }
    private IllegalArgumentException bad(String why) { return new IllegalArgumentException("JSON at " + pos + ": " + why); }
    private void space() { while (pos < text.length() && " \t\r\n".indexOf(text.charAt(pos)) >= 0) pos++; }
    private char take() { if (pos == text.length()) throw bad("unexpected EOF"); return text.charAt(pos++); }
    private Object value(int depth) {
        if (depth > 32) throw bad("nesting limit");
        space();
        char c = take();
        if (c == '"') return string();
        if (c == '{') {
            Map<String,Object> out = new LinkedHashMap<>();
            space(); if (pos < text.length() && text.charAt(pos) == '}') { pos++; return out; }
            do {
                space(); if (take() != '"') throw bad("object key required");
                String key = string();
                space(); if (take() != ':') throw bad("colon required");
                if (out.containsKey(key)) throw bad("duplicate key " + key);
                out.put(key, value(depth + 1));
                space(); c = take();
                if (c == '}') return out;
                if (c != ',') throw bad("comma required");
            } while (true);
        }
        if (c == '[') {
            List<Object> out = new ArrayList<>();
            space(); if (pos < text.length() && text.charAt(pos) == ']') { pos++; return out; }
            do {
                out.add(value(depth + 1)); space(); c = take();
                if (c == ']') return out;
                if (c != ',') throw bad("comma required");
            } while (true);
        }
        pos--;
        for (String literal : List.of("true", "false", "null")) {
            if (text.startsWith(literal, pos)) {
                pos += literal.length();
                return literal.equals("null") ? null : Boolean.valueOf(literal);
            }
        }
        int start = pos;
        if (text.charAt(pos) == '-') pos++;
        if (pos == text.length() || !Character.isDigit(text.charAt(pos))) throw bad("value required");
        if (text.charAt(pos) == '0') pos++;
        else while (pos < text.length() && text.charAt(pos) >= '0' && text.charAt(pos) <= '9') pos++;
        try { return Long.valueOf(text.substring(start, pos)); }
        catch (NumberFormatException e) { throw bad("integer out of range"); }
    }
    private String string() {
        StringBuilder out = new StringBuilder();
        while (true) {
            char c = take();
            if (c == '"') return out.toString();
            if (c < 32) throw bad("control character");
            if (c == '\\') {
                c = take();
                switch (c) {
                    case '"': case '\\': case '/': break;
                    case 'b': c = '\b'; break;
                    case 'f': c = '\f'; break;
                    case 'n': c = '\n'; break;
                    case 'r': c = '\r'; break;
                    case 't': c = '\t'; break;
                    case 'u':
                        int code = 0;
                        for (int i = 0; i < 4; i++) {
                            int digit = Character.digit(take(), 16);
                            if (digit < 0) throw bad("unicode escape");
                            code = code * 16 + digit;
                        }
                        c = (char)code; break;
                    default: throw bad("escape");
                }
            }
            out.append(c);
        }
    }
    public static String write(Object value) {
        if (value == null) return "null";
        if (value instanceof Boolean || value instanceof Number) return value.toString();
        if (value instanceof String) {
            StringBuilder out = new StringBuilder("\"");
            for (char c : ((String)value).toCharArray()) {
                if (c == '"' || c == '\\') out.append('\\').append(c);
                else if (c < 32 || Character.isSurrogate(c)) out.append(String.format("\\u%04x", (int)c));
                else out.append(c);
            }
            return out.append('"').toString();
        }
        List<String> parts = new ArrayList<>();
        if (value instanceof Map) {
            ((Map<?,?>)value).forEach((k,v) -> parts.add(write(k.toString()) + ":" + write(v)));
            return "{" + String.join(",", parts) + "}";
        }
        if (value instanceof Collection) {
            for (Object item : (Collection<?>)value) parts.add(write(item));
            return "[" + String.join(",", parts) + "]";
        }
        throw new IllegalArgumentException("Not JSON: " + value.getClass());
    }
    @SuppressWarnings("unchecked")
    public static Map<String,Object> object(Object value, String... keys) {
        if (!(value instanceof Map)) throw new IllegalArgumentException("Expected object");
        Map<String,Object> map = (Map<String,Object>)value;
        Set<String> allowed = Set.of(keys);
        for (String key : map.keySet()) if (!allowed.contains(key)) throw new IllegalArgumentException("Unknown field: " + key);
        for (String key : allowed) if (!map.containsKey(key)) throw new IllegalArgumentException("Missing field: " + key);
        return map;
    }
    public static String string(Object value) {
        if (!(value instanceof String) || ((String)value).isEmpty()) throw new IllegalArgumentException("Nonempty string required");
        return (String)value;
    }
    public static List<?> array(Object value) {
        if (!(value instanceof List)) throw new IllegalArgumentException("Array required");
        return (List<?>)value;
    }
}
