package diff;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.atomic.AtomicReference;

/** The barrier starts each round; it does not publish the write performed afterwards.
 * Volatile ready supplies that edge. A separate JVM synchronized target supplies exclusion. */
public class MemoryModel {
    static int data;
    static volatile int ready;
    static int count;
    public static void publish(int value) { data=value; ready=1; }
    public static int consume() { while(ready==0) Thread.yield(); return data; }
    public static synchronized void increment() { count++; }
    static void await(CyclicBarrier b) { try { b.await(); } catch(Exception e) { throw new RuntimeException(e); } }
    public static void main(String[] args) throws Exception {
        final int rounds=2000;
        final CyclicBarrier begin=new CyclicBarrier(3), end=new CyclicBarrier(3);
        final AtomicReference<Throwable> failure=new AtomicReference<Throwable>();
        Thread writer=new Thread(new Runnable() { public void run() { for(int i=1;i<=rounds;i++) {
            await(begin); publish(i); await(end);
        } } });
        Thread reader=new Thread(new Runnable() { public void run() { for(int i=1;i<=rounds;i++) {
            await(begin); int value=consume(); if(value!=i) failure.set(new AssertionError("publication "+value+"/"+i)); await(end);
        } } });
        writer.start(); reader.start();
        for(int i=1;i<=rounds;i++) { ready=0; data=0; await(begin); await(end); }
        writer.join(); reader.join(); if(failure.get()!=null) throw new AssertionError(failure.get());
        Thread[] workers=new Thread[4];
        for(int n=0;n<workers.length;n++) { workers[n]=new Thread(new Runnable(){ public void run(){ for(int i=0;i<2000;i++) increment(); }}); workers[n].start(); }
        for(Thread t:workers)t.join();
        if(count!=8000)throw new AssertionError("exclusion "+count);
        System.out.println("publication="+rounds+" synchronized="+count);
    }
}
