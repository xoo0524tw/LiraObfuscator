package diff;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/** Parent shares VM/program classes; children deliberately shadow only application classes. */
public class SharedRuntimeLoaders {
    public static class Value { public static int number = 1; }
    public static class Payload {
        public static int read() { return Value.number; }
        public static Class<?> kind() { return Value.class; }
        public static int roundTrip(Callable<Integer> callback) throws Exception {
            int before = Value.number;
            int middle = callback.call().intValue();
            return before * 10000 + middle * 100 + Value.number;
        }
    }
    public static int marker() { return 7; }

    static class Child extends URLClassLoader {
        Child() { super(new URL[]{SharedRuntimeLoaders.class.getProtectionDomain().getCodeSource().getLocation()},
                SharedRuntimeLoaders.class.getClassLoader()); }
        protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.equals(Value.class.getName()) && !name.equals(Payload.class.getName()))
                return super.loadClass(name, resolve);
            Class<?> c = findLoadedClass(name);
            if (c == null) c = findClass(name);
            if (resolve) resolveClass(c);
            return c;
        }
    }

    static int read(Method m) throws Exception { return ((Integer)m.invoke(null)).intValue(); }
    static void exercise() throws Exception {
        try (Child a = new Child(); Child b = new Child()) {
            Class<?> av = a.loadClass(Value.class.getName()), bv = b.loadClass(Value.class.getName());
            av.getField("number").setInt(null, 11); bv.getField("number").setInt(null, 22);
            Class<?> ap = a.loadClass(Payload.class.getName()), bp = b.loadClass(Payload.class.getName());
            final Method ar = ap.getMethod("read"), br = bp.getMethod("read");
            System.out.println("a=" + read(ar) + ",b=" + read(br) + ",parent=" + Value.number);
            System.out.println("classes=" + (ap.getMethod("kind").invoke(null) == av) + ":"
                    + (bp.getMethod("kind").invoke(null) == bv));
            final Method nested = bp.getMethod("roundTrip", Callable.class);
            Callable<Integer> inner = new Callable<Integer>() { public Integer call() throws Exception { return read(ar); } };
            final Callable<Integer> saved = inner;
            Callable<Integer> outer = new Callable<Integer>() {
                public Integer call() throws Exception { return ((Integer)nested.invoke(null, saved)).intValue() % 100; }
            };
            System.out.println("reentrant=" + ap.getMethod("roundTrip", Callable.class).invoke(null, outer));
            final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
            Thread[] threads = new Thread[6];
            for (int n = 0; n < threads.length; n++) {
                final boolean first = (n & 1) == 0;
                threads[n] = new Thread(new Runnable() { public void run() {
                    try { for (int i = 0; i < 1500; i++) if (read(first ? ar : br) != (first ? 11 : 22))
                        throw new AssertionError("cross-loader static state"); }
                    catch (Throwable t) { failure.compareAndSet(null, t); }
                }});
                threads[n].start();
            }
            for (Thread t : threads) t.join();
            if (failure.get() != null) throw new AssertionError(failure.get());
            System.out.println("concurrent=9000");
        }
    }

    static WeakReference<ClassLoader> transientCaller(ReferenceQueue<ClassLoader> q) throws Exception {
        Child child = new Child();
        child.loadClass(Value.class.getName()).getField("number").setInt(null, 31);
        if (read(child.loadClass(Payload.class.getName()).getMethod("read")) != 31)
            throw new AssertionError("transient context");
        child.close();
        return new WeakReference<ClassLoader>(child, q);
    }

    public static void main(String[] args) throws Exception {
        exercise();
        ReferenceQueue<ClassLoader> queue = new ReferenceQueue<ClassLoader>();
        List<WeakReference<ClassLoader>> refs = new ArrayList<WeakReference<ClassLoader>>();
        for (int i = 0; i < 16; i++) refs.add(transientCaller(queue));
        int reclaimed = 0;
        for (int attempt = 0; attempt < 60 && reclaimed < refs.size(); attempt++) {
            System.gc();
            byte[][] pressure = new byte[8][];
            for (int i = 0; i < pressure.length; i++) pressure[i] = new byte[256 * 1024];
            Thread.sleep(10);
            while (queue.poll() != null) reclaimed++;
        }
        if (reclaimed != refs.size()) throw new AssertionError("caller loader retention " + reclaimed + "/" + refs.size());
        System.out.println("unloaded=" + reclaimed + "/" + refs.size());
    }
}
