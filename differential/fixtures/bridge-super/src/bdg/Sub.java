package bdg;
public class Sub extends dep.Base implements dep.PFace {
    public int probe() { return super.answer(); }
    public int probeField() { return super.answer; }
    public int defaultSuper() { return dep.PFace.super.d(); }
    public int virt() { return new Sub().pub(); }
    private dep.Opt helper() { return null; }
    public int probePriv() { Object o = helper(); return o == null ? 6 : 8; }
    public int nullRecv() {
        Sub s = null;
        try { return s.pub(); }
        catch (NullPointerException e) { return -1; }
    }
    public static void main(String[] args) {
        Sub s = new Sub();
        System.out.println("probe=" + safe(new Run() { public int run() { return s.probe(); } }));
        System.out.println("field=" + safe(new Run() { public int run() { return s.probeField(); } }));
        System.out.println("defaultSuper=" + safe(new Run() { public int run() { return s.defaultSuper(); } }));
        System.out.println("virt=" + safe(new Run() { public int run() { return s.virt(); } }));
        System.out.println("priv=" + safe(new Run() { public int run() { return s.probePriv(); } }));
        System.out.println("nullRecv=" + safe(new Run() { public int run() { return s.nullRecv(); } }));
    }
    interface Run { int run(); }
    static String safe(Run r) {
        try { return String.valueOf(r.run()); }
        catch (Throwable t) { return t.getClass().getName(); }
    }
}
