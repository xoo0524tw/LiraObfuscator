package net.allenpixel.obfuscator.vmtool;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;

/** ADR-006 §2.5 hierarchy provider, implemented as a fail-closed guard.
 *
 *  The clause reads as though a site whose common superclass cannot be resolved should fall back
 *  to the legacy path. It cannot arise, and the reason is worth recording rather than rediscovering:
 *  every label a stub emits has exactly one predecessor. The handler label is reached only through
 *  its implicit exception edge, the join label only through the single goto that targets it, and
 *  nothing else branches. A merge is what forces ASM to ask for a common superclass, so with no
 *  merge there is no query. HandlerFrameProbe measured this directly: the exact arena shape with a
 *  long result, a Frame local assigned before the protected region and a Throwable local in the
 *  handler produced two StackMapTable entries and zero getCommonSuperClass calls.
 *
 *  So this is not a provider that answers, and not a per-site fallback. It is a tripwire: if a
 *  future stub shape does create a merge, the conversion fails here with the two types named
 *  instead of ASM calling Class.forName on payload classes (which initializes them, and for
 *  optional or renamed types either throws or silently picks Object and lets an illegal program
 *  verify). Tests assert the counter stays at zero, which is what keeps the measurement above true
 *  rather than merely once-observed. */
final class StubHierarchy extends ClassWriter {
    private int queries;
    private String firstPair = "";

    StubHierarchy(ClassReader seed, int flags) { super(seed, flags); }

    @Override
    protected String getCommonSuperClass(String type1, String type2) {
        queries++;
        if (firstPair.isEmpty()) firstPair = type1 + " and " + type2;
        throw new IllegalStateException("stub generation needed a common superclass for " + type1
                + " and " + type2 + ". Every label in a stub has exactly one predecessor, so a merge"
                + " should be impossible; this shape is new and must be reasoned about, not resolved"
                + " by loading payload classes.");
    }

    /** Zero for every shape this emitter produces. A non-zero value means the measurement in the
     *  class comment no longer holds and the reasoning above has to be redone. */
    int queries() { return queries; }

    String firstPair() { return firstPair; }
}
