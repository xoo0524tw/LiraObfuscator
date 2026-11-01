package net.allenpixel.obfuscator.vmrt;

/** One virtual invocation. Registers are typed by construction: primitives in w (raw bits),
 *  references in r. Stub code writes parameters directly — no boxing on entry. */
public final class Frame {
    public final long[] w;
    public final Object[] r;
    public Object ret;
    /** Raw-bits return slot for primitive returns — the stub reads it directly with zero
     *  unboxing, so primitive-returning methods never allocate a boxed value. */
    public long retW;
    boolean returned;
    Object[] mons;
    int monCount;

    /** Lease state, carried on the Frame itself so tracking a lease never allocates.
     *  owner holds the acquiring arena, not a Thread: an active frame must keep its arena
     *  reachable, and holding the arena instead of the thread keeps every idle frame free
     *  of thread references. Cleared on release. */
    boolean active;
    FrameArena owner;
    int depth;
    long generation;
    /** Largest register extent ever acquired in this frame. Retained across release so a
     *  narrow method reusing a wide frame still clears the whole written range. */
    int wHigh;
    int rHigh;

    public Frame(int wc, int rc) {
        w = new long[wc];
        r = new Object[rc];
    }

    void pushMonitor(Object o) {
        if (mons == null) mons = new Object[4];
        else if (monCount == mons.length) {
            Object[] grown = new Object[monCount * 2];
            System.arraycopy(mons, 0, grown, 0, monCount);
            mons = grown;
        }
        mons[monCount++] = o;
    }
}
