package net.allenpixel.obfuscator.vmrt;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** T7 runtime lifecycle source checks. Deliberately uses live fixed thread pools and
 *  reference queues; a GC deadline without collection is a failure/inconclusive result,
 *  never an unload pass. No compiler, subprocess or product artifact is invoked here. */
public final class RuntimeLifecycleCheck {
    private static final long TIMEOUT_SECONDS = 20L;
    private static final int WORKERS = 4;
    private static final Consumer<Frame> PROBE = f -> {
        if (f.r[0] instanceof Error) {
            f.r[1] = f.r[0];
            f.ret = f.r[0];
            throw (Error) f.r[0];
        }
        if (f.r[0] instanceof Runnable) ((Runnable) f.r[0]).run();
        f.w[0]++;
    };

    public static void main(String[] args) throws Exception {
        ExecutorService workers = newPool(WORKERS);
        try {
            firstUseRace(workers, false);
            firstUseRace(workers, true);
            constantCopyRace(workers);
            programConstantsRace(workers);
            programConstantsRetryAndOwnership();
            recentProgramIdentityAndRetry();
            warmCacheReadsWithoutMonitor(workers);
            cacheGrowthRace(workers, false);
            cacheGrowthRace(workers, true);
            concurrentIntegrityEntries(workers);
            blockedInitializerDoesNotHoldCacheLock(workers);
            exceptionReferences();
            wrongLoaderPairs();
        } finally {
            stop(workers);
        }
        loaderUnloadAcrossLivePools();
        System.out.println("Runtime lifecycle checks passed; java=" + System.getProperty("java.version"));
    }

    private static ProgramStateCheck.FakePool pool(String name) {
        ProgramStateCheck.FakePool pool = ProgramStateCheck.typedPool(Isa.TYPED_INVOKE, name);
        configure(pool, name);
        return pool;
    }

    private static void configure(ProgramStateCheck.FakePool p, String name) {
        p.features = RuntimeAbi.FEATURE_SITES | RuntimeAbi.FEATURE_TYPED_INVOKE;
        p.code = new int[]{Isa.TYPED_INVOKE ^ ProgramStateCheck.KEY, 3, Isa.RET_I ^ ProgramStateCheck.KEY, 0};
        p.sites = new int[]{1, 3, 0, Isa.TYPED_INVOKE, 0, 0, 5, 9, 1, 0};
        p.consts = new Object[]{new Object[]{Isa.CALL_STATIC, "test/Target", "value", "(Ljava/lang/Object;)I", null}};
        p.adapters = new String[]{ProgramStateCheck.encrypt(name, 5, 0)};
        p.seal();
    }

    /** All cold builders enter Pool.code concurrently. The old synchronized Context
     *  implementation either fails holdsLock or times out before all builders arrive. */
    public static void firstUseRace(ExecutorService workers, boolean corrupt) throws Exception {
        final Context ctx = new Context(MethodHandles.lookup());
        final BlockingPool pool = new BlockingPool(ctx, false);
        configure(pool, ProgramStateCheck.adapterName(RuntimeLifecycleCheck.class));
        if (corrupt) pool.expectedChecksum++;
        List<Future<ProgramState>> results = new ArrayList<Future<ProgramState>>();
        for (int i = 0; i < WORKERS; i++) {
            results.add(workers.submit(new Callable<ProgramState>() {
                public ProgramState call() {
                    try { return ctx.program(pool, 4); }
                    catch (IllegalStateException failure) {
                        if (!corrupt || !failure.getMessage().contains("integrity")) throw failure;
                        return null;
                    }
                }
            }));
        }
        try { await(pool.entered, "concurrent program accessor entry"); }
        finally { pool.release.countDown(); }
        ProgramState winner = null;
        for (Future<ProgramState> result : results) {
            ProgramState state = get(result);
            if (corrupt) require(state == null, "corrupt first use published state");
            else {
                if (winner == null) winner = state;
                require(state == winner, "cold race returned a losing candidate");
            }
        }
        require(pool.checksumReads.get() == WORKERS, "every candidate must verify before publication");
        pool.block = false;
        if (corrupt) {
            pool.seal();
            require(ctx.program(pool, 4) != null, "failure cached instead of allowing repair/retry");
            return;
        }
        final ProgramState shared = winner;
        final CountDownLatch ready = new CountDownLatch(WORKERS), start = new CountDownLatch(1);
        List<Future<AdapterEntry>> adapters = new ArrayList<Future<AdapterEntry>>();
        for (int i = 0; i < WORKERS; i++) {
            adapters.add(workers.submit(new Callable<AdapterEntry>() {
                public AdapterEntry call() throws Exception {
                    ready.countDown();
                    await(start, "adapter race start");
                    AdapterEntry entry = shared.resolveAdapter(0, ctx);
                    Frame f = Frames.acquire(1, 2, Frames.CLEAR_HIGH_WATER);
                    try {
                        f.r[0] = new Runnable() {
                            public void run() { require(!Thread.holdsLock(ctx), "target executes under Context lock"); }
                        };
                        entry.adapter.invokeExact(f);
                        require(f.w[0] == 1, "adapter invocation shared scratch across threads");
                    } catch (Throwable t) { throw new AssertionError("adapter race failed", t); }
                    finally { Frames.release(f); }
                    return entry;
                }
            }));
        }
        try { await(ready, "adapter race ready"); }
        finally { start.countDown(); }
        AdapterEntry first = null;
        for (Future<AdapterEntry> result : adapters) {
            AdapterEntry entry = get(result);
            if (first == null) first = entry;
            require(entry == first, "adapter CAS winner differs across threads");
        }
    }

    public static void constantCopyRace(ExecutorService workers) throws Exception {
        final Context ctx = new Context(MethodHandles.lookup());
        final BlockingPool pool = new BlockingPool(ctx, true);
        List<Future<Object[]>> results = new ArrayList<Future<Object[]>>();
        for (int i = 0; i < WORKERS; i++) results.add(workers.submit(new Callable<Object[]>() {
            public Object[] call() { return ctx.constants(pool, 4); }
        }));
        try { await(pool.entered, "concurrent constants accessor entry"); }
        finally { pool.release.countDown(); }
        Object[] winner = null;
        for (Future<Object[]> result : results) {
            Object[] row = get(result);
            if (winner == null) winner = row;
            require(row == winner, "constants race returned a losing copy");
            require(row != pool.consts && row[0] != pool.consts[0], "constant template was shared");
        }
    }

    public static void concurrentIntegrityEntries(ExecutorService workers) throws Exception {
        final ProgramStateCheck.FakePool pool = pool(ProgramStateCheck.adapterName(RuntimeLifecycleCheck.class));
        final ProgramState state = new Context(MethodHandles.lookup()).program(pool, 4);
        final CountDownLatch ready = new CountDownLatch(WORKERS), start = new CountDownLatch(1);
        List<Future<Void>> tasks = new ArrayList<Future<Void>>();
        for (int i = 0; i < WORKERS; i++) tasks.add(workers.submit(new Callable<Void>() {
            public Void call() throws Exception {
                ready.countDown();
                await(start, "integrity entry start");
                for (int n = 0; n < 64; n++) state.enter();
                return null;
            }
        }));
        try { await(ready, "integrity workers ready"); }
        finally { start.countDown(); }
        for (Future<Void> task : tasks) get(task);
        require(pool.checksumReads.get() == 1 + WORKERS, "concurrent entries skipped or duplicated checks");
    }

    public static void programConstantsRace(ExecutorService workers) throws Exception {
        final Context ctx = new Context(MethodHandles.lookup());
        final BlockingPool pool = new BlockingPool(ctx, true);
        configure(pool, ProgramStateCheck.adapterName(RuntimeLifecycleCheck.class));
        pool.block = false;
        final ProgramState state = ctx.program(pool, 4);
        pool.block = true;
        List<Future<Object[]>> tasks = new ArrayList<Future<Object[]>>();
        for (int i = 0; i < WORKERS; i++) tasks.add(workers.submit(new Callable<Object[]>() {
            public Object[] call() { return state.constants(); }
        }));
        try { await(pool.entered, "program constants first-use race"); }
        finally { pool.release.countDown(); }
        Object[] canonical = null;
        for (Future<Object[]> task : tasks) {
            Object[] row = get(task);
            if (canonical == null) canonical = row;
            require(row == canonical && row == ctx.constants(pool, 4), "program cached a losing constants copy");
        }
        Object resolved = new Object();
        canonical[0] = resolved;
        require(state.constants()[0] == resolved && ctx.constants(pool, 4)[0] == resolved,
                "lazy resolution was detached from the canonical caller row");
    }

    public static void programConstantsRetryAndOwnership() {
        Context caller = new Context(MethodHandles.lookup());
        ThrowingConstantsPool pool = new ThrowingConstantsPool();
        configure(pool, ProgramStateCheck.adapterName(RuntimeLifecycleCheck.class));
        ProgramState first = caller.program(pool, 4), second = caller.program(pool, 5);
        pool.fail = true;
        try {
            first.constants();
            throw new AssertionError("failed constants copy was accepted");
        } catch (ConstantsFailure expected) { }
        pool.fail = false;
        Object[] row = first.constants();
        require(row == caller.constants(pool, 4), "repaired constants did not use canonical Context row");
        require(second.constants() != row, "constants crossed codeId identity");
        require(new Context(MethodHandles.lookup()).program(pool, 4).constants() != row,
                "constants crossed caller Context identity");
        ProgramStateCheck.FakePool other = pool(ProgramStateCheck.adapterName(RuntimeLifecycleCheck.class));
        require(caller.program(other, 4).constants() != row, "constants crossed actual Pool identity");
    }

    private static final class ConstantsFailure extends RuntimeException { }

    private static final class ThrowingConstantsPool extends ProgramStateCheck.FakePool {
        boolean fail;
        public Object[] consts(int id) {
            if (fail) throw new ConstantsFailure();
            return super.consts(id);
        }
    }

    public static void recentProgramIdentityAndRetry() {
        Context ctx = new Context(MethodHandles.lookup());
        ProgramStateCheck.FakePool first = new CollidingPool(), second = new CollidingPool();
        ProgramState a = ctx.program(first, Integer.MAX_VALUE);
        ProgramState b = ctx.program(first, 4);
        ProgramState c = ctx.program(second, Integer.MAX_VALUE);
        for (int i = 0; i < 100; i++) {
            require(ctx.program(first, Integer.MAX_VALUE) == a, "recent program crossed codeId/Pool identity");
            require(ctx.program(first, Integer.MAX_VALUE) == a, "recent program changed on repeat hit");
            require(ctx.program(first, 4) == b, "fallback lost same-Pool canonical row");
            require(ctx.program(second, Integer.MAX_VALUE) == c, "equal Pool objects shared recent program");
        }
        require(new Context(MethodHandles.lookup()).program(first, Integer.MAX_VALUE) != a,
                "recent program crossed caller ownership");
        ProgramStateCheck.FakePool broken = new CollidingPool();
        broken.expectedChecksum++;
        for (int i = 0; i < 2; i++) {
            try {
                ctx.program(broken, Integer.MAX_VALUE);
                throw new AssertionError("recent program bypassed first-use integrity");
            } catch (IllegalStateException expected) {
                require(expected.getMessage().contains("integrity"), "wrong recent program failure");
            }
            require(ctx.program(second, Integer.MAX_VALUE) == c, "failed candidate poisoned recent program");
        }
        require(broken.checksumReads.get() == 2, "failed program was cached");
        broken.seal();
        ProgramState repaired = ctx.program(broken, Integer.MAX_VALUE);
        require(ctx.program(broken, Integer.MAX_VALUE) == repaired, "repaired recent row was not canonical");
        for (int i = 0; i < 64; i++) ctx.program(broken, Integer.MAX_VALUE).enter();
        require(broken.checksumReads.get() == 4, "recent hit changed integrity interval");
    }

    /** A thread linking an unrelated program may hold the short publication
     *  monitor. Already-published entries must remain usable by other threads. */
    public static void warmCacheReadsWithoutMonitor(ExecutorService workers) throws Exception {
        final Context ctx = new Context(MethodHandles.lookup());
        final ProgramStateCheck.FakePool pool = pool(ProgramStateCheck.adapterName(RuntimeLifecycleCheck.class));
        final ProgramState state = ctx.program(pool, 4);
        final ProgramState other = ctx.program(pool, 5);
        final Object[] constants = ctx.constants(pool, 4);
        synchronized (ctx) {
            List<Future<Void>> tasks = new ArrayList<Future<Void>>();
            for (int i = 0; i < WORKERS; i++) tasks.add(workers.submit(new Callable<Void>() {
                public Void call() {
                    require(ctx.program(pool, 4) == state, "warm program identity changed");
                    require(ctx.program(pool, 4) == state, "recent program identity changed");
                    require(ctx.program(pool, 5) == other, "warm fallback identity changed");
                    require(ctx.constants(pool, 4) == constants, "warm constants identity changed");
                    return null;
                }
            }));
            for (Future<Void> task : tasks) get(task);
        }
    }

    /** Stress both identity-index publication and simultaneous distinct codeId
     *  insertion. Equal Pool objects still belong to separate cache namespaces. */
    public static void cacheGrowthRace(ExecutorService workers, boolean sharedPool) throws Exception {
        final Context ctx = new Context(MethodHandles.lookup());
        final ProgramStateCheck.FakePool[] pools = new ProgramStateCheck.FakePool[WORKERS];
        final ProgramState[][] states = new ProgramState[WORKERS][33];
        final Object[][][] constants = new Object[WORKERS][33][];
        for (int i = 0; i < WORKERS; i++) {
            pools[i] = sharedPool && i > 0 ? pools[0] : new CollidingPool();
            configure(pools[i], ProgramStateCheck.adapterName(RuntimeLifecycleCheck.class));
        }
        final CountDownLatch ready = new CountDownLatch(WORKERS), start = new CountDownLatch(1);
        List<Future<Void>> tasks = new ArrayList<Future<Void>>();
        for (int i = 0; i < WORKERS; i++) {
            final int worker = i;
            tasks.add(workers.submit(new Callable<Void>() {
                public Void call() throws Exception {
                    ready.countDown();
                    await(start, "cache growth start");
                    for (int n = 0; n < 33; n++) {
                        int codeId = n == 0 ? 4 : 128 + worker * 32 + n - 1;
                        states[worker][n] = ctx.program(pools[worker], codeId);
                        constants[worker][n] = ctx.constants(pools[worker], codeId);
                    }
                    return null;
                }
            }));
        }
        try { await(ready, "cache growth ready"); }
        finally { start.countDown(); }
        for (Future<Void> task : tasks) get(task);
        for (int worker = 0; worker < WORKERS; worker++) {
            for (int n = 0; n < 33; n++) {
                int codeId = n == 0 ? 4 : 128 + worker * 32 + n - 1;
                ProgramState state = states[worker][n];
                Object[] copy = constants[worker][n];
                require(ctx.program(pools[worker], codeId) == state && state.pool == pools[worker]
                        && state.codeId == codeId, "program lost or rebound during concurrent growth");
                require(ctx.constants(pools[worker], codeId) == copy && copy != pools[worker].consts
                        && copy[0] != pools[worker].consts[0], "constant row lost, rebound or shared template");
            }
            for (int other = 0; other < worker; other++) {
                require((states[worker][0] == states[other][0]) == sharedPool,
                        "Pool equals/hashCode replaced identity or same-key publication was not canonical");
                require((constants[worker][0] == constants[other][0]) == sharedPool,
                        "constants crossed Pool identities or lost canonical publication");
            }
        }
    }

    private static final class CollidingPool extends ProgramStateCheck.FakePool {
        public boolean equals(Object other) { return other instanceof CollidingPool; }
        public int hashCode() { return 1; }
    }

    private static final class BlockingPool extends ProgramStateCheck.FakePool {
        final Context ctx;
        final boolean constants;
        final CountDownLatch entered = new CountDownLatch(WORKERS), release = new CountDownLatch(1);
        volatile boolean block = true;
        BlockingPool(Context ctx, boolean constants) { this.ctx = ctx; this.constants = constants; }
        private void unlocked() { require(!Thread.holdsLock(ctx), "Pool accessor under Context lock"); }
        private void rendezvous() {
            entered.countDown();
            try { await(release, "Pool accessor release"); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new AssertionError(e); }
        }
        public int abi() { unlocked(); return super.abi(); }
        public int features() { unlocked(); return super.features(); }
        public String generator() { unlocked(); return super.generator(); }
        public int wCount(int id) { unlocked(); return super.wCount(id); }
        public int rCount(int id) { unlocked(); return super.rCount(id); }
        public int[] sites(int id) { unlocked(); return super.sites(id); }
        public String[] adapters(int id) { unlocked(); return super.adapters(id); }
        public int opcodeKey() { unlocked(); return super.opcodeKey(); }
        public int checksum(int id) { unlocked(); return super.checksum(id); }
        public int key(int id) { unlocked(); return super.key(id); }
        public int[] code(int id) { unlocked(); if (block && !constants) rendezvous(); return super.code(id); }
        public Object[] consts(int id) { unlocked(); if (block && constants) rendezvous(); return super.consts(id); }
    }

    private static final class InitGate {
        static final CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
    }
    private static final class BlockingTarget {
        static {
            InitGate.entered.countDown();
            try { await(InitGate.release, "blocked target initializer"); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new ExceptionInInitializerError(e); }
        }
        static void touch() { }
    }

    public static void blockedInitializerDoesNotHoldCacheLock(ExecutorService workers) throws Exception {
        final ProgramStateCheck.FakePool pool = pool(ProgramStateCheck.adapterName(RuntimeLifecycleCheck.class));
        Future<Integer> blocked = workers.submit(new Callable<Integer>() {
            public Integer call() { return invoke(pool, new Runnable() { public void run() { BlockingTarget.touch(); } }); }
        });
        try {
            await(InitGate.entered, "target clinit entry");
            Future<Integer> independent = workers.submit(new Callable<Integer>() {
                public Integer call() { return invoke(pool, null); }
            });
            require(get(independent).intValue() == 1, "blocked clinit prevents another invocation");
        } finally { InitGate.release.countDown(); }
        require(get(blocked).intValue() == 1, "blocked invocation did not resume");
    }

    private static int invoke(Pool pool, Object argument) {
        Frame f = Frames.acquire(1, 2, Frames.CLEAR_HIGH_WATER);
        try {
            f.r[0] = argument;
            VM.run(4, f, pool, MethodHandles.lookup());
            return (int) f.retW;
        } finally { Frames.release(f); }
    }

    public static void exceptionReferences() throws Exception {
        ReferenceQueue<Object> queue = new ReferenceQueue<Object>();
        ExceptionRoots roots = throwAndRelease(queue);
        List<Reference<?>> refs = new ArrayList<Reference<?>>();
        refs.add(roots.error);
        awaitCollected(refs, queue, "exception with live Frame/arena/cache");
        // Keep the cache and frame strongly reachable throughout GC: collection must be
        // due to clearing, not merely because the entire arena disappeared.
        require(roots.frame.r[0] == null && roots.frame.r[1] == null && roots.frame.ret == null,
                "exception roots remain in frame");
        require(roots.arena.depth == 0 && roots.program.adapter(0) != null, "test roots unexpectedly absent");
        Frames.disable();
    }

    private static ExceptionRoots throwAndRelease(ReferenceQueue<Object> queue) {
        ProgramStateCheck.FakePool pool = pool(ProgramStateCheck.adapterName(RuntimeLifecycleCheck.class));
        ProgramState state = new Context(MethodHandles.lookup()).program(pool, 4);
        state.resolveAdapter(0, state.caller);
        Frame frame = Frames.acquire(1, 2, Frames.CLEAR_HIGH_WATER);
        FrameArena arena = frame.owner;
        Error expected = new AssertionError("per-invocation exception root");
        WeakReference<Object> ref = new WeakReference<Object>(expected, queue);
        try {
            frame.r[0] = expected;
            VM.run(4, frame, pool, MethodHandles.lookup());
            throw new AssertionError("target did not throw");
        } catch (Error actual) {
            require(actual == expected, "target Throwable identity changed");
        } finally { Frames.release(frame); }
        return new ExceptionRoots(ref, frame, arena, state);
    }

    private static final class ExceptionRoots {
        final WeakReference<Object> error;
        final Frame frame;
        final FrameArena arena;
        final ProgramState program;
        ExceptionRoots(WeakReference<Object> error, Frame frame, FrameArena arena, ProgramState program) {
            this.error = error; this.frame = frame; this.arena = arena; this.program = program;
        }
    }

    /** Child-defined caller, but no captured parent callback or parent static loader map.
     *  This class is also its own user exception, ensuring a stale exception pins the child. */
    public static final class Caller extends RuntimeException {
        private static final Consumer<Frame> ADAPTER = f -> {
            if (f.r[0] instanceof Caller) {
                f.r[1] = f.r[0];
                f.ret = f.r[0];
                throw (Caller) f.r[0];
            }
            f.r[1] = new Caller();
            f.w[0] = System.identityHashCode(Caller.class.getClassLoader());
        };
        public static MethodHandles.Lookup lookup() { return MethodHandles.lookup(); }
        public static String adapter() {
            for (Method method : Caller.class.getDeclaredMethods())
                if (method.isSynthetic() && method.getReturnType() == void.class
                        && java.util.Arrays.equals(method.getParameterTypes(), new Class<?>[]{Frame.class}))
                    return method.getName();
            throw new AssertionError("child adapter missing");
        }
        public static int exercise(Object opaquePool, int expected) {
            Pool pool = (Pool) opaquePool;
            Frame f = Frames.acquire(1, 2, Frames.CLEAR_HIGH_WATER);
            try {
                VM.run(4, f, pool, MethodHandles.lookup());
                if (f.retW != expected) throw new AssertionError("cross-loader caller identity");
            } finally { Frames.release(f); }
            Caller failure = new Caller();
            f = Frames.acquire(1, 2, Frames.CLEAR_HIGH_WATER);
            try {
                f.r[0] = failure;
                VM.run(4, f, pool, MethodHandles.lookup());
                throw new AssertionError("child exception absent");
            } catch (Caller actual) {
                if (actual != failure) throw new AssertionError("child exception wrapped");
            } finally { Frames.release(f); }
            // Intentionally no Frames.disable: long-lived ThreadLocal entries must be safe.
            return expected;
        }
    }

    public static void wrongLoaderPairs() throws Exception {
        ProgramStateCheck.FakePool template = pool(Caller.adapter());
        ClassLoader child = new ChildLoader(false);
        Pool foreignPool = (Pool) Proxy.newProxyInstance(child, new Class<?>[]{Pool.class}, new PoolHandler(template));
        try {
            ProgramState.create(new Context(MethodHandles.lookup()), foreignPool, 4);
            throw new AssertionError("foreign defining-loader Pool accepted");
        } catch (IllegalStateException expected) {
            require(expected.getMessage().contains("different class loaders"), "wrong Pool failure reason");
        }
        Class<?> isolatedCaller = Class.forName(Caller.class.getName(), true, new ChildLoader(true));
        MethodHandles.Lookup lookup = (MethodHandles.Lookup) isolatedCaller.getMethod("lookup").invoke(null);
        try {
            ProgramState.create(new Context(lookup), template, 4);
            throw new AssertionError("same-name foreign Frame descriptor accepted");
        } catch (IllegalStateException expected) {
            require(expected.getMessage().contains("different Frame identity"), "wrong Frame failure reason");
        }
    }

    public static void loaderUnloadAcrossLivePools() throws Exception {
        ExecutorService[] pools = {newPool(2), newPool(2)};
        ReferenceQueue<Object> queue = new ReferenceQueue<Object>();
        List<Reference<?>> roots = new ArrayList<Reference<?>>();
        // Keep one parent Pool alive across all children, with the same codeId and siteId.
        // A cache keyed by Pool/codeId alone would dispatch the first child's adapter.
        ProgramStateCheck.FakePool sharedTemplate = pool(Caller.adapter());
        try {
            for (boolean isolated : new boolean[]{false, true}) {
                for (int i = 0; i < 3; i++) useChild(pools, isolated, sharedTemplate, roots, queue);
            }
            flushAllWorkers(pools);
            awaitCollected(roots, queue, "six child loaders across two live fixed pools");
            require(sharedTemplate.code.length == 4, "parent Pool did not survive unload check");
            for (ExecutorService pool : pools) require(!pool.isShutdown(), "worker pool died before unload observation");
            flushAllWorkers(pools);
        } finally {
            for (ExecutorService pool : pools) stop(pool);
        }
    }

    private static void useChild(ExecutorService[] pools, boolean isolated, ProgramStateCheck.FakePool template,
                                 List<Reference<?>> roots, ReferenceQueue<Object> queue) throws Exception {
        ClassLoader child = new ChildLoader(isolated);
        Class<?> caller = Class.forName(Caller.class.getName(), true, child);
        String adapter = (String) caller.getMethod("adapter").invoke(null);
        require(adapter.equals(Caller.adapter()), "same compiled caller has a different adapter name");
        Object actualPool = template;
        if (isolated) {
            Class<?> childPool = Class.forName(Pool.class.getName(), true, child);
            actualPool = Proxy.newProxyInstance(child, new Class<?>[]{childPool}, new PoolHandler(template));
        }
        final Object supplied = actualPool;
        final Method exercise = caller.getMethod("exercise", Object.class, int.class);
        final int expected = System.identityHashCode(child);
        final CountDownLatch ready = new CountDownLatch(WORKERS), start = new CountDownLatch(1);
        List<Future<Integer>> tasks = new ArrayList<Future<Integer>>();
        for (ExecutorService pool : pools) {
            for (int i = 0; i < 2; i++) tasks.add(pool.submit(new Callable<Integer>() {
                public Integer call() throws Exception {
                    ready.countDown();
                    await(start, "child first-use start");
                    try { return (Integer) exercise.invoke(null, supplied, expected); }
                    catch (InvocationTargetException e) { throw new AssertionError("child invocation failed", e.getCause()); }
                }
            }));
        }
        try { await(ready, "all live workers reached child"); }
        finally { start.countDown(); }
        for (Future<Integer> task : tasks) require(get(task).intValue() == expected, "wrong child result");
        roots.add(new WeakReference<Object>(child, queue));
        roots.add(new WeakReference<Object>(caller, queue));
    }

    private static final class PoolHandler implements InvocationHandler {
        final ProgramStateCheck.FakePool pool;
        PoolHandler(ProgramStateCheck.FakePool pool) { this.pool = pool; }
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            // The interface may be child-defined. Use the parent template's matching public
            // method, never cast the proxy to the parent's same-name Pool interface.
            Method accessor = ProgramStateCheck.FakePool.class.getMethod(method.getName(), method.getParameterTypes());
            try { return accessor.invoke(pool, args); }
            catch (InvocationTargetException e) { throw e.getCause(); }
        }
    }

    private static final class ChildLoader extends ClassLoader {
        final boolean isolated;
        ChildLoader(boolean isolated) { super(RuntimeLifecycleCheck.class.getClassLoader()); this.isolated = isolated; }
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            boolean local = name.equals(Caller.class.getName()) || (isolated && runtimeClass(name));
            if (!local) return super.loadClass(name, resolve);
            synchronized (getClassLoadingLock(name)) {
                Class<?> type = findLoadedClass(name);
                if (type == null) {
                    byte[] bytes = classBytes(name);
                    type = defineClass(name, bytes, 0, bytes.length);
                }
                if (resolve) resolveClass(type);
                return type;
            }
        }
        private static boolean runtimeClass(String name) {
            String prefix = "net.allenpixel.obfuscator.vmrt.";
            if (!name.startsWith(prefix)) return false;
            String simple = name.substring(prefix.length());
            int nested = simple.indexOf('$');
            if (nested >= 0) simple = simple.substring(0, nested);
            return ("|Isa|RuntimeAbi|ProgramState|Context|VM|SiteSpec|AdapterEntry|Frames|FrameArena|Frame|Pool|")
                    .contains("|" + simple + "|");
        }
        private byte[] classBytes(String name) throws ClassNotFoundException {
            String resource = name.replace('.', '/') + ".class";
            try (InputStream in = getParent().getResourceAsStream(resource)) {
                if (in == null) throw new ClassNotFoundException(resource);
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                for (int n; (n = in.read(buffer)) != -1;) bytes.write(buffer, 0, n);
                return bytes.toByteArray();
            } catch (java.io.IOException e) { throw new ClassNotFoundException(name, e); }
        }
    }

    private static void flushAllWorkers(ExecutorService[] pools) throws Exception {
        final CountDownLatch ready = new CountDownLatch(WORKERS), release = new CountDownLatch(1);
        List<Future<Void>> tasks = new ArrayList<Future<Void>>();
        for (ExecutorService pool : pools) for (int i = 0; i < 2; i++) tasks.add(pool.submit(new Callable<Void>() {
            public Void call() throws Exception {
                ready.countDown();
                await(release, "worker flush release");
                return null;
            }
        }));
        try { await(ready, "all workers flushed"); }
        finally { release.countDown(); }
        for (Future<Void> task : tasks) get(task);
    }

    private static void awaitCollected(List<Reference<?>> roots, ReferenceQueue<Object> queue, String label)
            throws InterruptedException {
        long before = collections(), deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
        Set<Reference<?>> observed = new HashSet<Reference<?>>();
        while (observed.size() < roots.size() && System.nanoTime() - deadline < 0) {
            System.gc();
            Reference<?> ref = queue.remove(50L);
            if (ref != null) observed.add(ref);
            while ((ref = queue.poll()) != null) observed.add(ref);
        }
        long after = collections();
        System.out.println(label + ": queue=" + observed.size() + "/" + roots.size()
                + ", gc=" + before + "->" + after + ", deadlineSeconds=" + TIMEOUT_SECONDS
                + ", heapUsed=" + ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed());
        require(before >= 0 && after > before, "GC not observed: unload result inconclusive");
        require(observed.size() == roots.size(), "unload/retention deadline exceeded: " + label);
        for (Reference<?> root : roots) require(root.get() == null && observed.contains(root), "root not enqueued");
    }

    private static long collections() {
        long total = 0;
        boolean known = false;
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            long n = gc.getCollectionCount();
            if (n >= 0) { total += n; known = true; }
        }
        return known ? total : -1;
    }

    private static ExecutorService newPool(int size) {
        final AtomicInteger ids = new AtomicInteger();
        return Executors.newFixedThreadPool(size, new ThreadFactory() {
            public Thread newThread(Runnable task) {
                Thread thread = new Thread(task, "runtime-lifecycle-" + ids.incrementAndGet());
                thread.setDaemon(true);
                thread.setContextClassLoader(RuntimeLifecycleCheck.class.getClassLoader());
                return thread;
            }
        });
    }

    private static void stop(ExecutorService pool) throws InterruptedException {
        pool.shutdownNow();
        require(pool.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS), "worker shutdown timed out");
    }
    private static <T> T get(Future<T> result) throws Exception { return result.get(TIMEOUT_SECONDS, TimeUnit.SECONDS); }
    private static void await(CountDownLatch latch, String label) throws InterruptedException {
        require(latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS), "timeout: " + label);
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
