package diff;
import java.lang.ref.*;
import java.net.*;

/** Each loader owns its runtime/DLL. Native global roots must not keep it alive. */
public class LoaderLifecycle {
    public static class Payload {
        static int count;
        public static int work(String value) { count++; return value.substring(1).length()+count-1; }
    }
    static WeakReference<ClassLoader> once(URL jar, ReferenceQueue<ClassLoader> queue) throws Exception {
        URLClassLoader loader=new URLClassLoader(new URL[]{jar},null);
        Object value=loader.loadClass("diff.LoaderLifecycle$Payload").getMethod("work",String.class).invoke(null,"abcd");
        if(!Integer.valueOf(3).equals(value))throw new AssertionError(value);
        WeakReference<ClassLoader> ref=new WeakReference<ClassLoader>(loader,queue);
        loader.close(); return ref;
    }
    public static void main(String[] args) throws Exception {
        URL jar=LoaderLifecycle.class.getProtectionDomain().getCodeSource().getLocation();
        ReferenceQueue<ClassLoader> queue=new ReferenceQueue<ClassLoader>();
        WeakReference<?>[] roots=new WeakReference<?>[12];
        for(int i=0;i<roots.length;i++)roots[i]=once(jar,queue);
        int unloaded=0;
        for(int retry=0;retry<150 && unloaded<roots.length;retry++) {
            System.gc(); System.runFinalization(); Thread.sleep(30);
            while(queue.poll()!=null)unloaded++;
        }
        if(unloaded!=roots.length)throw new AssertionError("retained loaders="+(roots.length-unloaded));
        System.out.println("unloaded="+unloaded);
    }
}
