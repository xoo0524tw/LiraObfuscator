package diff;
import java.net.URL;
import java.net.URLClassLoader;

public class IsolatedLoaders {
    public static class Payload {
        static int value;
        public static int step() { return ++value; }
    }
    public static void main(String[] args) throws Exception {
        URL jar = IsolatedLoaders.class.getProtectionDomain().getCodeSource().getLocation();
        try (URLClassLoader a = new URLClassLoader(new URL[]{jar}, null);
             URLClassLoader b = new URLClassLoader(new URL[]{jar}, null)) {
            Class<?> ca = a.loadClass("diff.IsolatedLoaders$Payload"), cb = b.loadClass("diff.IsolatedLoaders$Payload");
            System.out.println("isolated=" + (ca != cb));
            System.out.println(ca.getMethod("step").invoke(null));
            System.out.println(cb.getMethod("step").invoke(null));
            System.out.println(ca.getMethod("step").invoke(null));
        }
    }
}
