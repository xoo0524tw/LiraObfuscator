package bench;

import java.lang.management.*;
import java.lang.reflect.Method;

/** Independent allocation sanity check on the actual executing thread, outside JMH. */
public final class AllocationProbe {
    private static volatile long sink;
    private static volatile Object referenceSink;
    private static long run(ProtectionBenchmark state, String name, int count) {
        long sum = 0;
        for (int i=0;i<count;i++) {
            switch(name) {
                case "tiny": sum ^= state.tiny(); break;
                case "loop": sum ^= state.loop(); break;
                case "invoke": sum ^= state.invoke(); break;
                case "array": sum ^= state.array(); break;
                case "strings": referenceSink = state.strings(); break;
                case "authorization": sum += state.authorization() ? 1 : 0; break;
                case "exceptions": sum ^= state.exceptions(); break;
                default: throw new IllegalArgumentException(name);
            }
        }
        sink = sum; return sum;
    }
    private static long collections() {
        long value=0; for (GarbageCollectorMXBean gc:ManagementFactory.getGarbageCollectorMXBeans()) value += gc.getCollectionCount();
        return value;
    }
    public static void main(String[] args) throws Exception {
        String workload=args[0]; int count=50000;
        Object bean=ManagementFactory.getThreadMXBean();
        Class<?> type=Class.forName("com.sun.management.ThreadMXBean");
        if (!(Boolean)type.getMethod("isThreadAllocatedMemorySupported").invoke(bean)) throw new UnsupportedOperationException("allocation counter unsupported");
        boolean enabledBefore=(Boolean)type.getMethod("isThreadAllocatedMemoryEnabled").invoke(bean);
        type.getMethod("setThreadAllocatedMemoryEnabled",boolean.class).invoke(bean,true);
        Method bytes=type.getMethod("getThreadAllocatedBytes",long.class);
        long threadId=Thread.currentThread().getId();
        ProtectionBenchmark state=args.length>1 && args[1].equals("native-arithmetic")
            ? (ProtectionBenchmark)Class.forName("bench.NativeArithmeticBenchmark").getDeclaredConstructor().newInstance()
            : new ProtectionBenchmark();
        state.setup(); run(state,workload,20000);
        long gcBefore=collections();
        long before=(Long)bytes.invoke(bean,threadId);
        run(state,workload,count);
        long after=(Long)bytes.invoke(bean,threadId);
        long gcAfter=collections();
        if (before<0 || after<before) throw new IllegalStateException("invalid allocation counter");
        System.out.println("{\"workload\":\""+workload+"\",\"counterEnabledBefore\":"+enabledBefore+",\"operations\":"+count+",\"bytesPerOp\":"
            +(double)(after-before)/count+",\"gcCollections\":"+(gcAfter-gcBefore)+",\"checksum\":"+sink+"}");
    }
}
