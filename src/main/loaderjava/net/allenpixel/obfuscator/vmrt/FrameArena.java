package net.allenpixel.obfuscator.vmrt;

import java.util.Arrays;

/** Per-thread Frame retention behind a bounded cache. Reachable only through the weak
 *  ThreadLocal value in {@link Frames} and through the frames it has handed out, so an idle
 *  arena stays collectable and never pins the payload loader.
 *
 *  Non-final with two overridable allocation points, allocate and growActive: the check harness
 *  injects OutOfMemoryError at each one by subclassing, which keeps a test seam out of the
 *  production hot path. Production sees a monomorphic call site that the JIT devirtualises. The
 *  arena's own construction is deliberately not injectable, because the only seam would be a
 *  replaceable factory inside shipped runtime code; Frames publishes the ThreadLocal entry only
 *  after construction returns, so a failure there leaves neither an arena nor a lease behind. */
class FrameArena {
    /** Cached depths. Not an execution limit: deeper recursion runs on spill frames. */
    static final int CACHED_DEPTH = 16;
    /** MAX_SLOT_PAYLOAD * CACHED_DEPTH equals MAX_CACHED_PAYLOAD exactly, so the retirement loop
     *  in install can never fire on frames this allocate produced. The per-slot cap is what really
     *  bounds retention; the total is defence in depth against an allocate that rounds sizes up.
     *  Changing either constant changes whether that loop is reachable. */
    static final long MAX_SLOT_PAYLOAD = 64L * 1024L;
    static final long MAX_CACHED_PAYLOAD = 1024L * 1024L;
    /** Corruption guard, not a capability limit. Real register counts are bounded by the
     *  lifted method's locals and stack; anything this large is damaged site metadata, and
     *  accepting it would mean allocating a megabyte-scale array per invocation. Mirrors the
     *  JVMS local-variable ceiling. */
    static final int MAX_REGISTERS = 1 << 16;
    private static final int INITIAL_ACTIVE = 8;

    final Frame[] cached = new Frame[CACHED_DEPTH];
    Frame[] active = new Frame[INITIAL_ACTIVE];
    int depth;
    long cachedPayload;
    long generation;

    Frame acquire(int wordCount, int referenceCount, int clearPolicy) {
        if (clearPolicy != Frames.CLEAR_HIGH_WATER)
            throw new IllegalArgumentException("unsupported clear policy: " + clearPolicy);
        if (wordCount < 0 || referenceCount < 0)
            throw new IllegalArgumentException("negative register count");
        if (wordCount > MAX_REGISTERS || referenceCount > MAX_REGISTERS)
            throw new IllegalArgumentException("register count past the corruption guard");
        long payload = 8L * wordCount + 8L * referenceCount;

        int d = depth;
        boolean cacheable = d < CACHED_DEPTH && payload <= MAX_SLOT_PAYLOAD;
        Frame cachedFrame = cacheable ? cached[d] : null;
        Frame frame = cachedFrame;
        if (frame != null && (frame.w.length < wordCount || frame.r.length < referenceCount))
            frame = null;

        Frame fresh = null;
        if (frame == null) {
            int allocW = wordCount;
            int allocR = referenceCount;
            if (cachedFrame != null) {
                int mergedW = Math.max(cachedFrame.w.length, wordCount);
                int mergedR = Math.max(cachedFrame.r.length, referenceCount);
                if (8L * mergedW + 8L * mergedR <= MAX_SLOT_PAYLOAD) {
                    allocW = mergedW;
                    allocR = mergedR;
                }
            }
            fresh = allocate(allocW, allocR);
            frame = fresh;
        }
        Frame[] stack = active;
        if (d == stack.length) stack = growActive(stack);

        // Every allocation is behind us. Nothing below can fail halfway, so a lease is
        // either fully committed or the arena is exactly as it was on entry.
        if (wordCount > frame.wHigh) frame.wHigh = wordCount;
        if (referenceCount > frame.rHigh) frame.rHigh = referenceCount;
        frame.returned = false;

        if (fresh != null && cacheable) install(d, fresh);
        active = stack;
        active[d] = frame;
        depth = d + 1;
        frame.active = true;
        frame.owner = this;
        frame.depth = d;
        frame.generation = ++generation;
        return frame;
    }

    void release(Frame frame) {
        if (frame == null) throw new IllegalArgumentException("null frame");
        if (!frame.active)
            throw new IllegalStateException("frame is not active: already released or never acquired");
        if (frame.owner != this)
            throw new IllegalStateException("frame released by something other than the arena that handed it out");
        int d = depth - 1;
        if (d < 0 || active[d] != frame)
            throw new IllegalStateException("non-LIFO frame release");

        clear(frame);

        active[d] = null;
        depth = d;
        frame.active = false;
        frame.owner = null;
    }

    /** Frames are retained by depth slot. A cached frame is only reusable when it already
     *  fits the requested shape; otherwise a replacement is allocated and installed, never
     *  an outer frame still in use. Both sides of the budget are measured from the frame's
     *  real arrays, so a future allocate that rounds sizes up still accounts correctly. */
    private void install(int d, Frame fresh) {
        Frame old = cached[d];
        if (old != null) cachedPayload -= payloadOf(old);
        cached[d] = fresh;
        cachedPayload += payloadOf(fresh);
        // Only slots strictly above d are idle: every depth below d holds a frame that is
        // currently leased, and d itself is about to be. Retiring those would drop reuse
        // exactly while the thread is busy, so the budget yields to liveness instead.
        for (int i = CACHED_DEPTH - 1; i > d && cachedPayload > MAX_CACHED_PAYLOAD; i--) {
            Frame idle = cached[i];
            if (idle == null) continue;
            cached[i] = null;
            cachedPayload -= payloadOf(idle);
        }
    }

    /** Release-path clearing: no allocation, no class resolution, no user code, no integrity
     *  work. High-water marks survive, because they must keep covering the largest shape
     *  this frame has ever held. */
    private static void clear(Frame f) {
        Object[] r = f.r;
        for (int i = 0; i < f.rHigh; i++) r[i] = null;
        long[] w = f.w;
        for (int i = 0; i < f.wHigh; i++) w[i] = 0L;
        f.ret = null;
        f.retW = 0L;
        f.returned = false;
        Object[] mons = f.mons;
        if (mons != null) for (int i = 0; i < f.monCount; i++) mons[i] = null;
        f.monCount = 0;
    }

    static long payloadOf(Frame f) {
        return 8L * f.w.length + 8L * f.r.length;
    }

    Frame allocate(int wordCount, int referenceCount) {
        return new Frame(wordCount, referenceCount);
    }

    Frame[] growActive(Frame[] current) {
        return Arrays.copyOf(current, current.length * 2);
    }
}
