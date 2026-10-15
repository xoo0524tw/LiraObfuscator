package bdg;
public class IfaceProbe implements dep.Parent {
    public static int ifaceStatic() { return dep.Api.seven(); }
    public static int ifaceOptStatic() { Object o = dep.ApiOpt.make(); return o == null ? 7 : 8; }
    public int defaultSuper() { return dep.Parent.super.m(); }
    public static int classStatic() { return dep.Klass.seven(); }
    public static int classInstance() { return new dep.Klass().ivalue(); }
    public static void main(String[] args) {
        System.out.println("ifaceStatic=" + safe(new Run() { public int run() { return ifaceStatic(); } }));
        System.out.println("ifaceOptStatic=" + safe(new Run() { public int run() { return ifaceOptStatic(); } }));
        System.out.println("defaultSuper=" + safe(new Run() { public int run() { return new IfaceProbe().defaultSuper(); } }));
        System.out.println("classStatic=" + safe(new Run() { public int run() { return classStatic(); } }));
        System.out.println("classInstance=" + safe(new Run() { public int run() { return classInstance(); } }));
    }
    interface Run { int run(); }
    static String safe(Run r) {
        try { return String.valueOf(r.run()); }
        catch (Throwable t) { return t.getClass().getName(); }
    }
}
