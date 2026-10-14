package diff;

public class ClassInitialization {
    static final StringBuilder TRACE = new StringBuilder();
    static int init(String label, int n) { TRACE.append(label); return n; }
    static class Passive { static { TRACE.append("P"); } }
    static class Failing { static int VALUE = fail(); static int fail() { TRACE.append("F"); throw new RuntimeException("fixture"); } }
    interface Declaring { int VALUE = init("I",42); }
    static class Unrelated implements Declaring { static { TRACE.append("U"); } }
    static class Parent { static int VALUE = init("B",51); static int call() { return VALUE; } }
    static class Child extends Parent { static { TRACE.append("C"); } }
    interface BadField { int VALUE = initBad(); static int initBad() { TRACE.append("X"); throw new RuntimeException("fixture"); } }
    static class BadOwner implements BadField { static { TRACE.append("Y"); } }

    static String passive(Object object) {
        Class<?> first = Passive.class, second = Passive.class;
        Object cast = (Passive)null;
        boolean no = object instanceof Passive, nil = null instanceof Passive;
        Passive[] array = new Passive[2];
        Passive[][] multi = new Passive[2][3];
        Passive[][][] partial = new Passive[2][][];
        try { Object bad = (Passive)object; throw new AssertionError(bad); }
        catch (ClassCastException expected) { }
        try { Passive[] negative = new Passive[-1]; throw new AssertionError(negative); }
        catch (NegativeArraySizeException expected) { }
        return (first == second) + ":" + (cast == null) + ":" + no + ":" + nil + ":"
                + array.length + ":" + multi[0].length + ":" + partial.length + ":" + TRACE;
    }
    static String failingPassive(Object object) {
        Class<?> first = Failing.class, second = Failing.class;
        Object nil = (Failing)null;
        boolean no = object instanceof Failing;
        Failing[] array = new Failing[2];
        Failing[][] multi = new Failing[1][2];
        return (first == second) + ":" + (nil == null) + ":" + no + ":" + array.length + ":" + multi[0].length + ":" + TRACE;
    }
    static int interfaceRead() { return Unrelated.VALUE; }
    static int parentRead() { return Child.VALUE; }
    static int parentCall() { return Child.call(); }
    static int parentWrite() { Child.VALUE = 61; return Parent.VALUE; }
    static int failingRead() { return Failing.VALUE; }
    static int badInterfaceRead() { return BadOwner.VALUE; }
    static void printFailure(String label, boolean iface) {
        for (int n = 0; n < 2; n++) {
            try { System.out.println(label + ":value=" + (iface ? badInterfaceRead() : failingRead())); }
            catch (Throwable t) { System.out.println(label + ":" + n + "=" + t.getClass().getName() + ":" + TRACE); }
        }
    }
    public static void main(String[] args) {
        System.out.println("passive=" + passive(new Object()));
        System.out.println("failing-passive=" + failingPassive(new Object()));
        System.out.println("interface=" + interfaceRead() + ":" + TRACE);
        System.out.println("parent=" + parentRead() + ":" + TRACE);
        System.out.println("call=" + parentCall() + ":" + TRACE);
        System.out.println("write=" + parentWrite() + ":" + TRACE);
        printFailure("class-failure",false);
        printFailure("interface-failure",true);
        System.out.println("after=" + failingPassive(new Object()));
    }
}
