package diff;
public class OptionalDependency {
    public static int probe() { Library.value(); return 7; }
    public static int probeUsed() { Object o = Library.value(); return o == null ? 7 : 8; }
    public static int fieldRead() { Object o = Library.field; return o == null ? 7 : 8; }
    public static int fieldWriteNull() { Library.field = null; return 7; }
    public static String paramNull() { return Library.useParam(null); }
    public static int sideEffect() { Library.withSideEffect(); return Library.counter; }
    public static Object newMissing() { return new Opt(); }
    public static int instanceCall() { new Library().ivalue(); return 7; }
    public static String instanceParam() { return new Library().itake(null); }
    public static int ctorMissingParam() { new Holder(null); return 7; }
    public static int ifaceCall() { ((Iface) new Impl()).m(); return 7; }
    public static int instanceFieldRead() { Library lib = new Library(); Object o = lib.ivalue(); return o == null ? 7 : 8; }
    static void print(String label, Object v) {
        System.out.println(label + "=" + v);
    }
    public static void main(String[] args) {
        Library.counter = 0;
        Library.field = null;
        try { print("probe", probe()); } catch (Throwable t) { print("probe", t.getClass().getName()); }
        try { print("probeUsed", probeUsed()); } catch (Throwable t) { print("probeUsed", t.getClass().getName()); }
        try { print("fieldRead", fieldRead()); } catch (Throwable t) { print("fieldRead", t.getClass().getName()); }
        try { print("fieldWriteNull", fieldWriteNull()); } catch (Throwable t) { print("fieldWriteNull", t.getClass().getName()); }
        try { print("paramNull", paramNull()); } catch (Throwable t) { print("paramNull", t.getClass().getName()); }
        try { print("sideEffect", sideEffect()); } catch (Throwable t) { print("sideEffect", t.getClass().getName()); }
        try { print("newMissing", newMissing()); } catch (Throwable t) { print("newMissing", t.getClass().getName()); }
        try { print("instanceCall", instanceCall()); } catch (Throwable t) { print("instanceCall", t.getClass().getName()); }
        try { print("instanceParam", instanceParam()); } catch (Throwable t) { print("instanceParam", t.getClass().getName()); }
        try { print("ctorMissingParam", ctorMissingParam()); } catch (Throwable t) { print("ctorMissingParam", t.getClass().getName()); }
        try { print("ifaceCall", ifaceCall()); } catch (Throwable t) { print("ifaceCall", t.getClass().getName()); }
        try { print("instanceFieldRead", instanceFieldRead()); } catch (Throwable t) { print("instanceFieldRead", t.getClass().getName()); }
    }
}
