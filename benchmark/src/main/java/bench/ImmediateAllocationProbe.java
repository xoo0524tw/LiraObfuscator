package bench;
import java.lang.management.*;
import java.lang.reflect.Method;
public final class ImmediateAllocationProbe {
    private static volatile long sink;
    public static void main(String[] args) throws Exception {
        Object bean=ManagementFactory.getThreadMXBean(); Class<?> type=Class.forName("com.sun.management.ThreadMXBean");
        boolean enabled=(Boolean)type.getMethod("isThreadAllocatedMemoryEnabled").invoke(bean);
        type.getMethod("setThreadAllocatedMemoryEnabled",boolean.class).invoke(bean,true);
        Method bytes=type.getMethod("getThreadAllocatedBytes",long.class); long id=Thread.currentThread().getId();
        ImmediateBenchmark state=new ImmediateBenchmark(); state.setup();
        long sum=0; for(int i=0;i<20000;i++) sum^=state.immediates(); sink=sum;
        long before=(Long)bytes.invoke(bean,id); sum=0;
        for(int i=0;i<50000;i++) sum^=state.immediates(); sink=sum;
        long after=(Long)bytes.invoke(bean,id);
        if(before<0 || after<before)throw new IllegalStateException("allocation counter invalid");
        System.out.println("{\"workload\":\"immediates\",\"counterEnabledBefore\":"+enabled+",\"operations\":50000,\"bytesPerOp\":"+(double)(after-before)/50000+",\"checksum\":"+sink+"}");
    }
}
