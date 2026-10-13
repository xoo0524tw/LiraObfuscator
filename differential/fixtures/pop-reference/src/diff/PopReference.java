package diff;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lifter.applyShape maps 0x57 (pop) to `return pop(sk, kd, 5)` (Lifter.java:251), which
 * demands an int-kind operand and returns a negative depth for anything else. The walker
 * turns that into LiftFail, so any method that discards a reference-returning call is
 * skipped. The tool still exits 0 and only logs `[facet-vm] skipped ...`.
 *
 * 0x58 (pop2) has the same defect in its two-cat-1 branch: it pops kind 5 twice, so two
 * discarded references fail while a discarded long or double succeeds.
 *
 * Every method here is semantically trivial; the only thing under test is whether the
 * lifter accepts the discard.
 */
public class PopReference {
    static final StringBuilder SB = new StringBuilder();
    static final Map<String, String> MAP = new LinkedHashMap<>();

    /** pop of a reference: StringBuilder.append returns the builder. */
    static int appendThenLength(String s) {
        SB.append(s);
        return SB.length();
    }

    /** pop of a reference: Map.put returns the previous value. */
    static int putThenSize(String k, String v) {
        MAP.put(k, v);
        return MAP.size();
    }

    /** pop of an int: the control, this one lifts. */
    static int intThenZero(int x) {
        identity(x);
        return 0;
    }

    /** pop2 of a long (one cat-2 value): this one lifts. */
    static int longThenZero(long x) {
        wideIdentity(x);
        return 0;
    }

    static int identity(int x) { return x; }
    static long wideIdentity(long x) { return x; }

    public static void main(String[] args) {
        System.out.println("append=" + appendThenLength("ab"));
        System.out.println("append=" + appendThenLength("cd"));
        System.out.println("put=" + putThenSize("k1", "v1"));
        System.out.println("put=" + putThenSize("k2", "v2"));
        System.out.println("int=" + intThenZero(7));
        System.out.println("long=" + longThenZero(9L));
        System.out.println("sb=" + SB);
        System.out.println("map=" + MAP);
    }
}
