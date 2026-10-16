package dep;

/** Same runtime package as dep.Base, so protected members are reachable through a
 *  plain Base receiver with no subclass relation involved. Passing new Base() must
 *  keep working after conversion; narrowing the receiver to Child would turn both
 *  fieldGet and virtualCall into ClassCastException (R10 protected-same-package). */
public class Child extends Base {
    public static int fieldGet(Base b) { return b.value; }
    public static int fieldPut(Base b) { b.value = 40; return b.value; }
    public static int virtualCall(Base b) { return b.answer(); }
    public static int callOrdered(Base b) { return b.add(boom()); }
    public static int putOrdered(Base b) { b.value = boom(); return 1; }
    public static int nullGet() {
        Base b = null;
        return b.value;
    }
    public static int nullVirtual() {
        Base b = null;
        return b.answer();
    }
    static int boom() { return 1 / 0; }
}
