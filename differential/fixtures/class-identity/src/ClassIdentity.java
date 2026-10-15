public class ClassIdentity {
    public static Class<?> aclass() { return A.class; }
    public static Class<?> iclass() { return I.class; }
    public static Class<?> jclass() { return J.class; }
    public static Class<?> vclass() { return V.class; }
    public static Class<?> zclass() { return Z.class; }
    public static Class<?> intArrayClass() { return int[].class; }
    public static Class<?> aArrayClass() { return A[].class; }
    public static Class<?> iArrayClass() { return I[].class; }
    public static Object newA() { return new A(); }
    public static Object newI() { return new I(); }
    public static String callA() { return A.hello(); }
    public static String callI() { return I.hello(); }
    public static int fieldA() { return A.value; }
    public static int fieldI() { return I.value; }
    public static boolean isA(Object v) { return v instanceof A; }
    public static boolean isI(Object v) { return v instanceof I; }
    public static String castA(Object v) { return ((A) v).hello(); }
    public static int[] newInts(int n) { return new int[n]; }
    public static A[] newAs(int n) { return new A[n]; }
    public static int[][] multiInts() { return new int[2][3]; }
    public static A[][] multiAs() { return new A[2][3]; }
    static void print(String label, Object v) {
        System.out.println(label + "=" + v);
    }
    static void printClass(String label, ClassGetter g) {
        try { print(label, g.get().getName()); }
        catch (Throwable t) { print(label, t.getClass().getName() + ":" + t.getMessage()); }
    }
    interface ClassGetter { Class<?> get(); }
    public static void main(String[] args) {
        printClass("A", new ClassGetter() { public Class<?> get() { return aclass(); } });
        printClass("I", new ClassGetter() { public Class<?> get() { return iclass(); } });
        printClass("J", new ClassGetter() { public Class<?> get() { return jclass(); } });
        printClass("V", new ClassGetter() { public Class<?> get() { return vclass(); } });
        printClass("Z", new ClassGetter() { public Class<?> get() { return zclass(); } });
        printClass("int[]", new ClassGetter() { public Class<?> get() { return intArrayClass(); } });
        printClass("A[]", new ClassGetter() { public Class<?> get() { return aArrayClass(); } });
        printClass("I[]", new ClassGetter() { public Class<?> get() { return iArrayClass(); } });
        try { print("newA", newA().getClass().getName()); } catch (Throwable t) { print("newA", t.toString()); }
        try { print("newI", newI().getClass().getName()); } catch (Throwable t) { print("newI", t.toString()); }
        try { print("callA", callA()); } catch (Throwable t) { print("callA", t.toString()); }
        try { print("callI", callI()); } catch (Throwable t) { print("callI", t.toString()); }
        try { print("fieldA", fieldA()); } catch (Throwable t) { print("fieldA", t.toString()); }
        try { print("fieldI", fieldI()); } catch (Throwable t) { print("fieldI", t.toString()); }
        try { print("isA", isA(new A())); } catch (Throwable t) { print("isA", t.toString()); }
        try { print("isI", isI(new I())); } catch (Throwable t) { print("isI", t.toString()); }
        try { print("isA-null", isA(null)); } catch (Throwable t) { print("isA-null", t.toString()); }
        try { print("castA", castA(new A())); } catch (Throwable t) { print("castA", t.toString()); }
        try { print("newInts", newInts(3).length); } catch (Throwable t) { print("newInts", t.toString()); }
        try { A[] a = newAs(3); print("newAs", a.length + ":" + a.getClass().getName()); } catch (Throwable t) { print("newAs", t.toString()); }
        try { int[][] m = multiInts(); print("multiInts", m.length + "x" + m[0].length); } catch (Throwable t) { print("multiInts", t.toString()); }
        try { A[][] m = multiAs(); print("multiAs", m.length + "x" + m[0].length + ":" + m.getClass().getName()); } catch (Throwable t) { print("multiAs", t.toString()); }
    }
}
