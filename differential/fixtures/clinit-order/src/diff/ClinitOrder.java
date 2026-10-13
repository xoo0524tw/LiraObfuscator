package diff;

/** Class initialisation must happen at the same points as in plain Java. VM.classFor uses
 *  Class.forName(name, false, loader) which deliberately does NOT initialise, and the native
 *  interpreter reaches classes through JNI FindClass / AllocObject, whose initialisation
 *  guarantees are stated per function rather than per bytecode. */
public class ClinitOrder {
    static final StringBuilder TRACE = new StringBuilder();

    static class Dep {
        static { TRACE.append("Dep.clinit "); }
        static final int CONST = 7;
        int v;
        Dep(int v) { TRACE.append("Dep.init "); this.v = v; }
        static int seven() { TRACE.append("Dep.seven "); return CONST; }
    }

    static class Holder {
        static { TRACE.append("Holder.clinit "); }
        static int VALUE = 42;
    }

    static class Failing {
        static { TRACE.append("Failing.clinit "); if (true) throw new IllegalStateException("bad-clinit"); }
        static int get() { return 1; }
    }

    static int readStaticFirst() { TRACE.append("readStatic "); return Dep.seven(); }

    static int newFirst() { TRACE.append("newFirst "); Dep d = new Dep(1); return d.v; }

    static int fieldFirst() { TRACE.append("fieldFirst "); return Holder.VALUE; }

    static String failingTwice() {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 2; i++) {
            try {
                out.append(Failing.get());
            } catch (ExceptionInInitializerError e) {
                out.append("ExceptionInInitializerError/").append(e.getCause().getClass().getSimpleName()).append(' ');
            } catch (NoClassDefFoundError e) {
                out.append("NoClassDefFoundError ");
            } catch (Throwable t) {
                out.append(t.getClass().getSimpleName()).append(' ');
            }
        }
        return out.toString().trim();
    }

    static String snapshot() { return TRACE.toString().trim(); }

    public static void main(String[] argv) {
        TRACE.append("main ");
        System.out.println("staticCall=" + readStaticFirst());
        System.out.println("trace1=" + snapshot());

        TRACE.setLength(0); TRACE.append("main ");
        System.out.println("new=" + newFirst());
        System.out.println("trace2=" + snapshot());

        TRACE.setLength(0); TRACE.append("main ");
        System.out.println("getstatic=" + fieldFirst());
        System.out.println("trace3=" + snapshot());

        TRACE.setLength(0);
        System.out.println("failing=" + failingTwice());
        System.out.println("trace4=" + snapshot());
    }
}
