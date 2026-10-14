package diff;
import java.lang.management.ManagementFactory;
/** Quiescent checkpoints let the parent sample OS memory before continuing. */
public final class RetentionDriver {
    public static void main(String[] args) throws Exception {
        Object value=new Object();
        for(int batch=0;batch<10;batch++) {
            for(int i=0;i<10;i++)if(ReferenceRoots.roots(value,40000)!=value)throw new AssertionError("root");
            System.gc();Thread.sleep(50);
            System.out.println("CHECKPOINT "+batch+" "+ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed());
            System.out.flush(); if(System.in.read()<0)throw new AssertionError("missing checkpoint acknowledgement");
        }
        System.out.println("RETENTION_ROOTS_OK");
    }
}
