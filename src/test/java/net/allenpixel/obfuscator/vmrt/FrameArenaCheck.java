package net.allenpixel.obfuscator.vmrt;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;

/** Contract checks for the P2 frame arena (ADR-005 section 2). Lives in the runtime's own
 *  package so it can read package-private state directly, which keeps test seams out of the
 *  production classes. Every expected number below is derived by hand from the arena
 *  constants rather than observed once and frozen. */
public final class FrameArenaCheck {
    private static final int POLICY = Frames.CLEAR_HIGH_WATER;
    private static int count;

    public static void main(String[] args) throws Exception {
        leaseLifecycle();
        reuseAndReplacement();
        spillDepth();
        highWaterClearing();
        misuseRejection();
        argumentRejection();
        oversizeStaysOutOfTheCache();
        budgetHoldsByConstruction();
        budgetTrimRetiresIdleSlots();
        failedAcquireLeavesNoHalfLease();
        failedGrowLeavesNoHalfLease();
        staticEntryIsThreadConfined();
        disableIsRefusedWhileActive();
        arenaIsWeaklyRetained();
        System.out.println("Frame arena checks passed: " + count);
    }

    private static void leaseLifecycle() {
        FrameArena arena = new FrameArena();
        is(arena.depth, 0, "a fresh arena starts empty");
        is(arena.generation, 0L, "a fresh arena has issued no generations");

        Frame f = arena.acquire(8, 4, POLICY);
        is(arena.depth, 1, "acquire raises depth");
        same(arena.active[0], f, "the leased frame is recorded at its depth");
        isTrue(f.active, "a leased frame is active");
        same(f.owner, arena, "a leased frame names the arena that handed it out");
        is(f.depth, 0, "a leased frame records the depth it was taken at");
        is(f.generation, 1L, "the first lease carries generation one");
        is(f.wHigh, 8, "acquire raises the word high-water mark");
        is(f.rHigh, 4, "acquire raises the reference high-water mark");
        isTrue(!f.returned, "acquire clears the returned flag");
        same(arena.cached[0], f, "a cacheable shape is installed in its depth slot");
        is(arena.cachedPayload, 8L * 8 + 8L * 4, "the budget accounts the frame's real arrays");

        arena.release(f);
        is(arena.depth, 0, "release lowers depth");
        isTrue(arena.active[0] == null, "release drops the active slot");
        isTrue(!f.active, "a released frame is not active");
        isTrue(f.owner == null, "release drops the arena reference so an idle frame pins nothing");
        same(arena.cached[0], f, "release keeps the frame cached for reuse");
        is(arena.cachedPayload, 8L * 8 + 8L * 4, "release does not change the budget");
    }

    private static void reuseAndReplacement() {
        FrameArena arena = new FrameArena();
        Frame small = arena.acquire(4, 2, POLICY);
        arena.release(small);
        same(arena.acquire(4, 2, POLICY), small, "the same shape reuses the cached frame");
        arena.release(small);
        same(arena.acquire(2, 1, POLICY), small, "a narrower shape still fits the cached frame");
        arena.release(small);
        same(arena.acquire(4, 0, POLICY), small, "fewer references still fits the cached frame");
        arena.release(small);

        Frame wide = arena.acquire(32, 16, POLICY);
        isTrue(wide != small, "a shape the cache cannot fit allocates a replacement");
        isTrue(wide.w.length >= 32 && wide.r.length >= 16, "the replacement is large enough");
        same(arena.cached[0], wide, "the replacement takes over the depth slot");
        is(arena.cachedPayload, 8L * 32 + 8L * 16, "the displaced frame leaves the budget");
        is(small.wHigh, 4, "a displaced frame keeps its own high-water marks");
        isTrue(!small.active, "a displaced frame is not left marked active");
        arena.release(wide);

        same(arena.acquire(32, 16, POLICY), wide, "the replacement is now the reused frame");
        arena.release(wide);

        // Alternating incomparable shapes at the same depth converge in one merged allocation.
        FrameArena alt = new FrameArena();
        Frame a = alt.acquire(12, 1, POLICY);
        alt.release(a);
        Frame b = alt.acquire(2, 8, POLICY);
        isTrue(b != a, "a taller reference shape replaces the cached frame");
        is(b.w.length, 12, "replacement preserves previous word capacity");
        is(b.r.length, 8, "replacement grows reference capacity");
        alt.release(b);
        same(alt.acquire(12, 1, POLICY), b, "alternating back reuses the merged frame");
        alt.release(b);
        same(alt.acquire(2, 8, POLICY), b, "alternating forward reuses the merged frame");
        alt.release(b);
    }

    private static void spillDepth() {
        FrameArena arena = new FrameArena();
        Frame[] held = new Frame[64];
        for (int d = 0; d < held.length; d++) {
            held[d] = arena.acquire(4, 2, POLICY);
            is(arena.depth, d + 1, "depth tracks the nest at " + (d + 1));
            is(held[d].depth, d, "the frame at nest " + d + " records that depth");
            is(held[d].generation, (long) (d + 1), "generations increase monotonically");
            boolean distinct = true;
            for (int k = 0; k < d; k++) if (held[k] == held[d]) distinct = false;
            isTrue(distinct, "nest " + d + " leases its own frame");
            if (d < FrameArena.CACHED_DEPTH)
                same(arena.cached[d], held[d], "nest " + d + " is cached");
            else
                isTrue(notRetained(arena, held[d]), "a spill frame past the cached depth is not retained");
        }
        is(arena.cachedPayload, (long) FrameArena.CACHED_DEPTH * (8L * 4 + 8L * 2),
                "only the cached depths enter the budget");
        for (int d = held.length - 1; d >= 0; d--) {
            arena.release(held[d]);
            is(arena.depth, d, "unwinding returns to depth " + d);
        }

        // ADR-005 makes depth 17 ordinary: the 17th frame is a plain spill lease, not an error.
        Frame[] again = new Frame[17];
        for (int d = 0; d < again.length; d++) again[d] = arena.acquire(4, 2, POLICY);
        for (int d = 0; d < FrameArena.CACHED_DEPTH; d++)
            same(again[d], held[d], "the second descent reuses cached depth " + d);
        isTrue(again[16] != held[16], "the spill depth allocates again rather than reusing");
        isTrue(notRetained(arena, again[16]), "the spill depth stays uncached on the second descent");
        for (int d = again.length - 1; d >= 0; d--) arena.release(again[d]);
        is(arena.depth, 0, "the second descent unwinds cleanly");
    }

    private static void highWaterClearing() {
        FrameArena arena = new FrameArena();
        Object marker = new Object();
        Frame wide = arena.acquire(64, 32, POLICY);
        for (int i = 0; i < 64; i++) wide.w[i] = 0xDEADBEEFL + i;
        for (int i = 0; i < 32; i++) wide.r[i] = marker;
        wide.ret = marker;
        wide.retW = 0x5A5A5A5A5A5A5A5AL;
        wide.returned = true;
        wide.pushMonitor(marker);
        wide.pushMonitor(marker);
        is(wide.monCount, 2, "pushMonitor stacks the monitors");
        is(wide.mons.length, 4, "the monitor array starts at its documented capacity");
        arena.release(wide);

        isTrue(allZero(wide.w, 64), "release zeroes the whole written word range");
        isTrue(allNull(wide.r, 32), "release clears the whole written reference range");
        isTrue(wide.ret == null, "release clears the reference result slot");
        is(wide.retW, 0L, "release clears the raw result slot");
        isTrue(!wide.returned, "release clears the returned flag");
        is(wide.monCount, 0, "release drops the monitor count");
        isTrue(allNull(wide.mons, 2), "release clears the monitor slots it had filled");
        is(wide.wHigh, 64, "the word high-water mark survives release");
        is(wide.rHigh, 32, "the reference high-water mark survives release");

        Frame narrow = arena.acquire(4, 2, POLICY);
        same(narrow, wide, "a narrow method reuses the wide frame");
        is(narrow.wHigh, 64, "a narrow lease does not lower the word high-water mark");
        is(narrow.rHigh, 32, "a narrow lease does not lower the reference high-water mark");
        for (int i = 0; i < 64; i++) narrow.w[i] = i + 1;
        for (int i = 0; i < 32; i++) narrow.r[i] = marker;
        arena.release(narrow);
        isTrue(allZero(wide.w, 64),
                "a narrow lease still clears the frame's whole written word range");
        isTrue(allNull(wide.r, 32),
                "a narrow lease still clears the frame's whole written reference range");
    }

    private static void misuseRejection() {
        FrameArena arena = new FrameArena();
        Frame f = arena.acquire(4, 2, POLICY);
        arena.release(f);
        expect(IllegalStateException.class, () -> arena.release(f), "a second release of the same frame");
        is(arena.depth, 0, "a rejected duplicate release leaves depth alone");
        isTrue(!f.active, "a rejected duplicate release leaves the frame inactive");

        Frame outer = arena.acquire(4, 2, POLICY);
        Frame inner = arena.acquire(4, 2, POLICY);
        isTrue(outer != inner, "two live leases are two frames");
        expect(IllegalStateException.class, () -> arena.release(outer), "releasing out of LIFO order");
        is(arena.depth, 2, "a rejected non-LIFO release keeps both leases");
        isTrue(outer.active && inner.active, "both frames stay active after the rejection");
        same(arena.active[0], outer, "the rejected release leaves the active stack alone");
        same(arena.active[1], inner, "the rejected release leaves the inner slot alone");
        arena.release(inner);
        arena.release(outer);
        is(arena.depth, 0, "the correct order still unwinds after a rejection");

        expect(IllegalArgumentException.class, () -> arena.release(null), "releasing null");
    }

    private static void argumentRejection() {
        FrameArena arena = new FrameArena();
        Frame seed = arena.acquire(4, 2, POLICY);
        arena.release(seed);
        long budget = arena.cachedPayload;
        long generation = arena.generation;

        expect(IllegalArgumentException.class, () -> arena.acquire(4, 2, 0), "clear policy 0");
        expect(IllegalArgumentException.class, () -> arena.acquire(4, 2, 2), "clear policy 2");
        expect(IllegalArgumentException.class, () -> arena.acquire(4, 2, -1), "a negative clear policy");
        expect(IllegalArgumentException.class,
                () -> arena.acquire(-1, 0, POLICY), "a negative word count");
        expect(IllegalArgumentException.class,
                () -> arena.acquire(0, -1, POLICY), "a negative reference count");
        expect(IllegalArgumentException.class,
                () -> arena.acquire(FrameArena.MAX_REGISTERS + 1, 0, POLICY),
                "a word count past the corruption guard");
        expect(IllegalArgumentException.class,
                () -> arena.acquire(0, FrameArena.MAX_REGISTERS + 1, POLICY),
                "a reference count past the corruption guard");

        is(arena.depth, 0, "a rejected acquire leaves no lease");
        same(arena.cached[0], seed, "a rejected acquire leaves the cache alone");
        is(arena.cachedPayload, budget, "a rejected acquire leaves the budget alone");
        is(arena.generation, generation, "a rejected acquire does not burn a generation");

        // The guard is inclusive at its boundary, and a shape at the ceiling is still cacheable.
        Frame ceiling = arena.acquire(8192, 0, POLICY);
        is(ceiling.w.length, 8192, "the corruption guard boundary is inclusive");
        isTrue(ceiling.active, "a boundary-size frame leases normally");
        is(arena.cachedPayload, FrameArena.MAX_SLOT_PAYLOAD, "a ceiling-size shape enters the budget");
        arena.release(ceiling);

        // Past the slot ceiling the frame is usable but never retained.
        Frame over = arena.acquire(8193, 0, POLICY);
        isTrue(over.active, "an over-ceiling frame still leases");
        is(arena.cachedPayload, FrameArena.MAX_SLOT_PAYLOAD,
                "an over-ceiling frame stays out of the budget while leased");
        arena.release(over);
        same(arena.cached[0], ceiling, "an over-ceiling frame does not take over the slot");
        is(arena.cachedPayload, FrameArena.MAX_SLOT_PAYLOAD, "releasing it leaves the budget alone");
    }

    private static void oversizeStaysOutOfTheCache() {
        FrameArena arena = new FrameArena();
        Frame hot = arena.acquire(4, 2, POLICY);
        arena.release(hot);
        long budget = arena.cachedPayload;

        // 8 * 8192 + 8 * 1024 = 73728, past the 64 KiB slot ceiling.
        Frame big = arena.acquire(8192, 1024, POLICY);
        isTrue(big != hot, "an oversize request never lands in the hot frame");
        isTrue(big.w.length >= 8192 && big.r.length >= 1024, "the oversize frame is usable");
        isTrue(big.active, "the oversize frame leases normally");
        same(arena.cached[0], hot, "an oversize lease does not evict the small hot slot");
        is(arena.cachedPayload, budget, "an oversize lease stays out of the budget");
        arena.release(big);
        same(arena.cached[0], hot, "releasing the oversize frame still leaves the hot slot");
        is(arena.cachedPayload, budget, "the budget is unchanged after the oversize lease");
        same(arena.acquire(4, 2, POLICY), hot, "the hot frame survives an oversize neighbour");
        arena.release(hot);
    }

    private static void budgetHoldsByConstruction() {
        FrameArena arena = new FrameArena();
        Frame[] held = new Frame[FrameArena.CACHED_DEPTH];
        // MAX_SLOT_PAYLOAD * CACHED_DEPTH equals MAX_CACHED_PAYLOAD exactly, so filling every
        // cached slot with the largest cacheable shape reaches the budget without crossing it.
        for (int d = 0; d < held.length; d++) {
            held[d] = arena.acquire(8192, 0, POLICY);
            is(arena.cachedPayload, (long) (d + 1) * FrameArena.MAX_SLOT_PAYLOAD,
                    "the budget tracks the cached slots at depth " + d);
            same(arena.cached[d], held[d], "the ceiling shape is cached at depth " + d);
        }
        for (int d = held.length - 1; d >= 0; d--) arena.release(held[d]);
        boolean kept = true;
        for (int d = 0; d < held.length; d++) if (arena.cached[d] == null) kept = false;
        isTrue(kept, "no slot is retired when the budget is met exactly");
        is(arena.cachedPayload, FrameArena.MAX_CACHED_PAYLOAD, "the full cache sits at the budget");
    }

    private static void budgetTrimRetiresIdleSlots() {
        OversizeArena arena = new OversizeArena();
        Frame[] held = new Frame[FrameArena.CACHED_DEPTH];
        for (int d = 0; d < held.length; d++) held[d] = arena.acquire(1000, 1000, POLICY);
        for (int d = held.length - 1; d >= 0; d--) arena.release(held[d]);
        long oversized = FrameArena.payloadOf(held[0]);
        is(arena.cachedPayload, oversized * held.length,
                "a deep descent of oversized frames can pass the budget while every slot is leased");
        isTrue(arena.cachedPayload > FrameArena.MAX_CACHED_PAYLOAD, "the budget is genuinely exceeded");
        boolean noneRetired = true;
        for (int d = 0; d < held.length; d++) if (arena.cached[d] != held[d]) noneRetired = false;
        isTrue(noneRetired, "no leased slot is retired to meet the budget");

        // cached[0] holds 1000 + PAD words, so a wider request must replace it and trim.
        Frame wide = arena.acquire(1000 + OversizeArena.PAD + 1, 0, POLICY);
        isTrue(wide != held[0], "the wider shape replaces the cached slot");
        same(arena.cached[0], wide, "the replacement is installed at depth 0");
        isTrue(wide.active, "the frame that triggered the trim is the one being leased");
        isTrue(arena.cachedPayload <= FrameArena.MAX_CACHED_PAYLOAD, "the trim brings the budget back");

        long expected = oversized * held.length - oversized + FrameArena.payloadOf(wide);
        int retired = 0;
        for (int d = FrameArena.CACHED_DEPTH - 1; d > 0 && expected > FrameArena.MAX_CACHED_PAYLOAD; d--) {
            expected -= oversized;
            retired++;
        }
        is(arena.cachedPayload, expected, "the trim stops as soon as the budget is met");
        for (int d = FrameArena.CACHED_DEPTH - 1; d >= FrameArena.CACHED_DEPTH - retired; d--)
            isTrue(arena.cached[d] == null, "the highest idle slot was retired, depth " + d);
        for (int d = 1; d < FrameArena.CACHED_DEPTH - retired; d++)
            same(arena.cached[d], held[d], "a lower idle slot was kept, depth " + d);
        arena.release(wide);
        is(arena.depth, 0, "the trimming acquire still releases cleanly");
    }

    private static void failedAcquireLeavesNoHalfLease() {
        FaultyArena arena = new FaultyArena();
        Frame outer = arena.acquire(4, 2, POLICY);
        Frame[] cachedBefore = arena.cached.clone();
        Frame[] activeBefore = arena.active.clone();
        Frame[] activeArray = arena.active;
        long generation = arena.generation;
        long budget = arena.cachedPayload;

        // Ask for a shape the cache cannot serve, so the failure lands on the allocation itself.
        arena.failAllocateAt = arena.allocateCalls;
        expect(OutOfMemoryError.class,
                () -> arena.acquire(64, 32, POLICY), "an exhausted heap at allocate");
        is(arena.depth, 1, "a failed allocate leaves no lease");
        isTrue(arena.active == activeArray, "a failed allocate does not swap the active array");
        isTrue(Arrays.equals(arena.cached, cachedBefore), "a failed allocate leaves the cache alone");
        isTrue(Arrays.equals(arena.active, activeBefore), "a failed allocate leaves the active slots alone");
        is(arena.generation, generation, "a failed allocate does not burn a generation");
        is(arena.cachedPayload, budget, "a failed allocate leaves the budget alone");
        same(arena.cached[0], outer, "the outer lease still owns its cache slot");
        isTrue(outer.active, "the outer lease survives the failure");

        Frame recovered = arena.acquire(64, 32, POLICY);
        is(arena.depth, 2, "the arena recovers on the next acquire");
        isTrue(recovered.w.length >= 64 && recovered.r.length >= 32,
                "the recovered frame has the requested shape");
        arena.release(recovered);
        arena.release(outer);
        is(arena.depth, 0, "the lease taken before the failure still unwinds");
    }

    private static void failedGrowLeavesNoHalfLease() {
        FaultyArena arena = new FaultyArena();
        Frame[] deep = new Frame[8];
        for (int d = 0; d < deep.length; d++) deep[d] = arena.acquire(4, 2, POLICY);
        is(arena.depth, 8, "eight leases fill the active array");
        is(arena.active.length, 8, "the active array starts at its initial capacity");
        is(arena.growCalls, 0, "a full but not overflowing array needs no growth");

        arena.failGrowAt = arena.growCalls;
        expect(OutOfMemoryError.class,
                () -> arena.acquire(4, 2, POLICY), "an exhausted heap at growActive");
        is(arena.depth, 8, "a failed grow leaves no lease");
        is(arena.active.length, 8, "a failed grow leaves the active array alone");
        isTrue(arena.cached[8] == null, "the frame allocated before the failed grow was never installed");
        for (int d = 0; d < deep.length; d++)
            same(arena.active[d], deep[d], "a failed grow keeps lease " + d);

        for (int d = deep.length - 1; d >= 0; d--) arena.release(deep[d]);
        is(arena.depth, 0, "all eight leases unwind after a failed grow");

        arena.failGrowAt = -1;
        Frame[] deeper = new Frame[9];
        for (int d = 0; d < deeper.length; d++) deeper[d] = arena.acquire(4, 2, POLICY);
        is(arena.depth, 9, "the arena grows past the initial capacity once the failure is over");
        is(arena.active.length, 16, "growth doubles the active array");
        for (int d = deeper.length - 1; d >= 0; d--) arena.release(deeper[d]);
        is(arena.depth, 0, "the grown arena unwinds cleanly");
    }

    private static void staticEntryIsThreadConfined() throws Exception {
        Frames.disable();
        Frame f = Frames.acquire(8, 4, POLICY);
        isTrue(f.active, "the static entry leases a frame");
        f.w[0] = 7L;
        f.r[0] = new Object();
        f.ret = new Object();

        // A thread with no arena of its own cannot return somebody else's lease.
        final Throwable[] virgin = new Throwable[1];
        Thread t1 = new Thread(() -> {
            try { Frames.release(f); } catch (Throwable t) { virgin[0] = t; }
        });
        t1.start();
        t1.join();
        isTrue(virgin[0] instanceof IllegalStateException,
                "a thread that never acquired cannot release, got " + virgin[0]);

        // A thread with its own arena still cannot: identity is the arena, not the frame.
        final Throwable[] rival = new Throwable[1];
        Thread t2 = new Thread(() -> {
            Frame own = Frames.acquire(2, 1, POLICY);
            try { Frames.release(f); } catch (Throwable t) { rival[0] = t; }
            Frames.release(own);
            Frames.disable();
        });
        t2.start();
        t2.join();
        isTrue(rival[0] instanceof IllegalStateException,
                "a different arena cannot release this frame, got " + rival[0]);

        isTrue(f.active, "both foreign releases leave the lease alive");
        is(f.w[0], 7L, "a rejected foreign release does not clear the frame");
        isTrue(f.r[0] != null && f.ret != null, "a rejected foreign release keeps the reference slots");

        Frames.release(f);
        isTrue(!f.active, "the owning thread can still release after both rejections");
        is(f.w[0], 0L, "the eventual release clears the frame");
        isTrue(f.r[0] == null && f.ret == null, "the eventual release clears the reference slots");
        Frames.disable();
    }

    private static void disableIsRefusedWhileActive() {
        Frames.disable();
        Frame f = Frames.acquire(8, 4, POLICY);
        expect(IllegalStateException.class, Frames::disable, "disabling while a frame is leased");
        isTrue(f.active, "a refused disable keeps the lease");
        Frames.release(f);
        Frames.disable();
        Frame fresh = Frames.acquire(8, 4, POLICY);
        isTrue(fresh != f, "a disabled thread starts over with a new arena and a new frame");
        Frames.release(fresh);
        Frames.disable();
    }

    private static void arenaIsWeaklyRetained() throws Exception {
        Field field = Frames.class.getDeclaredField("ARENAS");
        field.setAccessible(true);
        Type declared = field.getGenericType();
        isTrue(declared instanceof ParameterizedType, "ARENAS is a parameterised ThreadLocal");
        Type value = ((ParameterizedType) declared).getActualTypeArguments()[0];
        isTrue(value instanceof ParameterizedType
                        && ((ParameterizedType) value).getRawType() == WeakReference.class,
                "ARENAS is declared as a ThreadLocal over java.lang.ref.WeakReference, got " + value);

        Frames.disable();
        touchArena();
        WeakReference<?> entry = (WeakReference<?>) ((ThreadLocal<?>) field.get(null)).get();
        isTrue(entry != null, "the entry exists once this thread has used the arena");
        isTrue(entry.getClass() == WeakReference.class,
                "the entry is the JDK's own WeakReference rather than a loader-defined holder, got "
                        + entry.getClass().getName());
        isTrue(entry.get() != null, "the arena is alive immediately after use");

        // Nothing but this weak reference can reach the arena now: release cleared Frame.owner,
        // so an idle arena and its cached frames are weakly reachable only and must be collected.
        boolean cleared = false;
        for (int i = 0; i < 50 && !cleared; i++) {
            byte[] ballast = new byte[1 << 20];
            if (ballast.length == 0) throw new AssertionError("unreachable");
            System.gc();
            cleared = entry.get() == null;
        }
        isTrue(cleared, "an idle arena is collectable, so it cannot pin the payload loader");
        Frames.disable();
    }

    /** Deliberately returns nothing: a Frame escaping into the caller's frame would keep the
     *  arena strongly reachable and the weak-retention check would prove nothing. */
    private static void touchArena() {
        Frame f = Frames.acquire(8, 4, POLICY);
        f.w[0] = 1L;
        Frames.release(f);
    }

    private static boolean notRetained(FrameArena arena, Frame f) {
        for (Frame c : arena.cached) if (c == f) return false;
        return true;
    }

    private static boolean allZero(long[] a, int n) {
        for (int i = 0; i < n; i++) if (a[i] != 0L) return false;
        return true;
    }

    private static boolean allNull(Object[] a, int n) {
        for (int i = 0; i < n; i++) if (a[i] != null) return false;
        return true;
    }

    private static void is(long actual, long expected, String what) {
        if (actual != expected)
            throw new AssertionError(what + ": expected " + expected + " but got " + actual);
        count++;
    }

    private static void same(Object actual, Object expected, String what) {
        if (actual != expected)
            throw new AssertionError(what + ": expected the identical object but got a different one");
        count++;
    }

    private static void isTrue(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
        count++;
    }

    private interface Act { void run(); }

    private static void expect(Class<? extends Throwable> want, Act act, String what) {
        try {
            act.run();
        } catch (Throwable t) {
            if (want.isInstance(t)) { count++; return; }
            throw new AssertionError(what + ": expected " + want.getSimpleName() + " but got " + t, t);
        }
        throw new AssertionError(what + ": expected " + want.getSimpleName() + " but nothing was thrown");
    }

    /** Rounds every allocation up past its request. MAX_SLOT_PAYLOAD * CACHED_DEPTH equals the
     *  budget exactly, so an oversizing allocate is the only way to drive the cached payload
     *  over it and exercise the retirement path at all. */
    static final class OversizeArena extends FrameArena {
        static final int PAD = 6000;

        @Override Frame allocate(int wordCount, int referenceCount) {
            return super.allocate(wordCount + PAD, referenceCount + PAD);
        }
    }

    /** Injects OutOfMemoryError at a chosen allocation point. Production never sees this
     *  subclass; the alternative would be null-check seams in the acquire hot path. */
    static final class FaultyArena extends FrameArena {
        int failAllocateAt = -1;
        int allocateCalls;
        int failGrowAt = -1;
        int growCalls;

        @Override Frame allocate(int wordCount, int referenceCount) {
            if (allocateCalls++ == failAllocateAt) throw new OutOfMemoryError("injected at allocate");
            return super.allocate(wordCount, referenceCount);
        }

        @Override Frame[] growActive(Frame[] current) {
            if (growCalls++ == failGrowAt) throw new OutOfMemoryError("injected at growActive");
            return super.growActive(current);
        }
    }

    private FrameArenaCheck() {}
}
