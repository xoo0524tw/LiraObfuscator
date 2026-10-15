package bdg;
public class Caller {
    public static int c$0() { return 100; }
    public static int c$1() { return 200; }
    public static int b$0() { return 300; }
    public static int c$0(int x) { return 1000 + x; }
    public static int probe() { return c$0() + dep.Helper.seven(); }
    public static int probeOverload() { return c$0(5) + dep.Helper.seven(1); }
    public static int probeOther() { return c$1() + b$0(); }
    public static int icall() { return c$0() + new dep.Helper().ivalue(); }
    public static void main(String[] args) {
        System.out.println("probe=" + safe(new Run() { public int run() { return probe(); } }));
        System.out.println("overload=" + safe(new Run() { public int run() { return probeOverload(); } }));
        System.out.println("other=" + safe(new Run() { public int run() { return probeOther(); } }));
        System.out.println("icall=" + safe(new Run() { public int run() { return icall(); } }));
        System.out.println("direct=" + safe(new Run() { public int run() { return c$0(); } }));
    }
    interface Run { int run(); }
    static String safe(Run r) {
        try { return String.valueOf(r.run()); }
        catch (Throwable t) { return t.getClass().getName(); }
    }
}
