package net.allenpixel.obfuscator.vmrt;

import java.lang.ref.WeakReference;

/** Stateless static entry point for stubs. A stub only ever needs two fixed descriptors, so
 *  it never has to reach an arena instance itself.
 *
 *  The ThreadLocal value is the JDK's own WeakReference rather than a loader-defined holder:
 *  a holder's Class would retain the payload loader for as long as the entry lives, even with
 *  a weak referent. An active frame holds its arena strongly through Frame.owner, so a live
 *  lease can never be collected out from under its stub. */
public final class Frames {
    /** v1 clear policy: release clears the used high-water range of w and r together with
     *  ret, retW, returned and the monitor slots. Encoded here because it decides whether a
     *  product and a runtime are interchangeable. */
    public static final int CLEAR_HIGH_WATER = 1;

    private static final ThreadLocal<WeakReference<FrameArena>> ARENAS =
            new ThreadLocal<WeakReference<FrameArena>>();

    private Frames() {}

    public static Frame acquire(int wordCount, int referenceCount, int clearPolicy) {
        return arena(true).acquire(wordCount, referenceCount, clearPolicy);
    }

    public static void release(Frame frame) {
        // Never create an arena here. A thread with no arena has no lease to return, and
        // manufacturing one would turn a contract violation into a silent success.
        arena(false).release(frame);
    }

    /** Drop this thread's arena entry entirely rather than leaving an empty shell behind.
     *  Only legal while no frame is active. */
    public static void disable() {
        FrameArena arena = peek();
        if (arena != null && arena.depth != 0)
            throw new IllegalStateException("arena disabled while frames are still active");
        ARENAS.remove();
    }

    private static FrameArena arena(boolean create) {
        FrameArena arena = peek();
        if (arena == null) {
            if (!create)
                throw new IllegalStateException("frame released on a thread that never acquired one");
            arena = new FrameArena();
            ARENAS.set(new WeakReference<FrameArena>(arena));
        }
        return arena;
    }

    private static FrameArena peek() {
        WeakReference<FrameArena> ref = ARENAS.get();
        return ref == null ? null : ref.get();
    }
}
