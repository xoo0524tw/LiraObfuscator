package bench;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;

/** Exact verification, first use, and separate warm/forced-GC allocation diagnostics. */
public final class P2Probe {
    private static volatile long sink;
    private static long collections() {
        long count = 0;
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            if (gc.getCollectionCount() < 0) return -1;
            count += gc.getCollectionCount();
        }
        return count;
    }
    private static long run(P2State state, String workload, int count) {
        long sum = 0;
        for (int i = 0; i < count; i++) sum += state.run(workload, i);
        sink = sum; return sum;
    }
    private static void check(P2State state, String workload, int count, long sum) {
        long expected = 0;
        for (int i = 0; i < count; i++) expected += state.expected(workload, i);
        if (sum != expected) throw new AssertionError("checksum mismatch: " + workload);
    }
    public static void main(String[] args) throws Exception {
        if (args.length != 6) throw new IllegalArgumentException("verify|startup|warm-stable|forced-gc workload depth sites polymorphism shape");
        String mode = args[0], workload = args[1];
        long setupStart = System.nanoTime();
        P2State state = new P2State(Integer.parseInt(args[2]), Integer.parseInt(args[3]), Integer.parseInt(args[4]), Integer.parseInt(args[5]));
        long setupNs = System.nanoTime() - setupStart;
        if (mode.equals("verify")) {
            for (int i = 0; i < 1024; i++) state.verify(workload, i);
            long checksum = run(state, workload, 1024); check(state, workload, 1024, checksum);
            System.out.println("{\"schema\":\"native-opt-p2-probe/1\",\"kind\":\"verify\",\"cases\":1024,\"checksum\":" + checksum + "}");
            return;
        }
        if (mode.equals("startup")) {
            long before = System.nanoTime(); long result = state.run(workload, 0); long firstNs = System.nanoTime() - before;
            if (result != state.expected(workload, 0)) throw new AssertionError("startup result mismatch");
            // Verification is after the timed first use; no target pre-warming.
            state.verify(workload, 0);
            System.out.println("{\"schema\":\"native-opt-p2-probe/1\",\"kind\":\"startup\",\"cases\":1,\"result\":" + result
                + ",\"setupNs\":" + setupNs + ",\"firstCallNs\":" + firstNs
                + ",\"internalLoadPhases\":\"not-instrumented\",\"osCache\":\"not-controlled\"}");
            return;
        }
        if (!mode.equals("warm-stable") && !mode.equals("forced-gc")) throw new IllegalArgumentException(mode);
        Object bean = ManagementFactory.getThreadMXBean();
        Class<?> type;
        try { type = Class.forName("com.sun.management.ThreadMXBean"); }
        catch (ClassNotFoundException unavailable) {
            System.out.println("{\"schema\":\"native-opt-p2-probe/1\",\"kind\":\"allocation\",\"status\":\"not-evaluated\",\"reason\":\"counter-unavailable\"}");
            return;
        }
        if (!type.isInstance(bean) || !(Boolean)type.getMethod("isThreadAllocatedMemorySupported").invoke(bean)) {
            System.out.println("{\"schema\":\"native-opt-p2-probe/1\",\"kind\":\"allocation\",\"status\":\"not-evaluated\",\"reason\":\"counter-unavailable\"}");
            return;
        }
        Method enabled = type.getMethod("isThreadAllocatedMemoryEnabled");
        boolean enabledBefore = (Boolean)enabled.invoke(bean);
        type.getMethod("setThreadAllocatedMemoryEnabled", boolean.class).invoke(bean, true);
        Method bytes = type.getMethod("getThreadAllocatedBytes", long.class);
        long thread = Thread.currentThread().getId();
        check(state, workload, 20000, run(state, workload, 20000));
        long forceBefore = collections();
        if (mode.equals("forced-gc")) System.gc();
        long forceAfter = collections();
        boolean forceObserved = forceBefore >= 0 && forceAfter > forceBefore;
        int count = mode.equals("forced-gc") ? 1 : 50000;
        long gcBefore = collections();
        long before = (Long)bytes.invoke(bean, thread);
        long checksum = run(state, workload, count);
        long after = (Long)bytes.invoke(bean, thread);
        long gcAfter = collections();
        check(state, workload, count, checksum);
        if (before < 0 || after < before || !(Boolean)enabled.invoke(bean)) throw new IllegalStateException("invalid allocation counter");
        String status = (mode.equals("forced-gc") ? forceObserved : gcBefore >= 0 && gcAfter == gcBefore) ? "observed" : "inconclusive";
        System.out.println("{\"schema\":\"native-opt-p2-probe/1\",\"kind\":\"allocation\",\"regime\":\"" + mode
            + "\",\"status\":\"" + status + "\",\"threadId\":" + thread + ",\"counterEnabledBefore\":" + enabledBefore
            + ",\"counterEnabled\":true,\"rawBeforeBytes\":" + before + ",\"rawAfterBytes\":" + after
            + ",\"allocatedBytes\":" + (after-before) + ",\"operations\":" + count + ",\"bytesPerOp\":" + ((double)(after-before)/count)
            + ",\"gcCollections\":" + (gcAfter-gcBefore) + ",\"forcedGcObserved\":" + forceObserved
            + ",\"arenaReclaimed\":\"not-instrumented\",\"checksum\":" + checksum
            + ",\"counterOverhead\":\"reflection-included-not-subtracted\""
            + ",\"postMeasurementHeapBytes\":" + ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed() + "}");
    }
}
