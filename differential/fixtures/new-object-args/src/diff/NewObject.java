package diff;

/**
 * VM.paramClasses slices an object descriptor as `desc.substring(i, end + 1)`, keeping both
 * the leading 'L' and the trailing ';'. classFor then calls
 * Class.forName("Ljava.lang.String;") and rethrows the ClassNotFoundException as
 * NoClassDefFoundError, so every `new X(objectArg)` inside a virtualized method fails at the
 * first invocation. Primitive descriptors (end == i, giving "I") and array descriptors
 * ("[C", "[Ljava/lang/String;") are already valid Class.forName names and are unaffected.
 */
public class NewObject {
    /** Control: no-arg constructor, paramClasses returns an empty array. */
    static String noArg() {
        return new Object().getClass().getName();
    }

    /** Control: primitive argument, descriptor "(I)V". */
    static String intArg(int n) {
        return new Counter(n).label();
    }

    /** Broken: object argument, descriptor "(Ljava/lang/String;)V". */
    static String objectArg(String s) {
        return new Wrapper(s).label();
    }

    /** Broken: two object arguments. */
    static String twoObjectArgs(String a, String b) {
        return new Pair(a, b).label();
    }

    /** Array argument, descriptor "([C)V" — Class.forName accepts "[C". */
    static String arrayArg(char[] c) {
        return new String(c);
    }

    /** Object array argument, descriptor "([Ljava/lang/String;)V". */
    static String objectArrayArg(String[] s) {
        return new Holder(s).label();
    }

    /** Mixed primitive and object, descriptor "(ILjava/lang/String;)V". */
    static String mixedArgs(int n, String s) {
        return new Mixed(n, s).label();
    }

    /**
     * Control for the invoke path that does NOT go through paramClasses: only CALL_NEW does.
     * A static or virtual call resolves by descriptor string in findMethod, so a String
     * argument is harmless there even though the same type breaks a constructor.
     */
    static String staticObjectArg(String s) {
        return echo(s);
    }

    static String echo(String s) { return "echo:" + s; }

    static final class Counter {
        private final int n;
        Counter(int n) { this.n = n; }
        String label() { return "counter:" + n; }
    }

    static final class Wrapper {
        private final String s;
        Wrapper(String s) { this.s = s; }
        String label() { return "wrapper:" + s; }
    }

    static final class Pair {
        private final String a, b;
        Pair(String a, String b) { this.a = a; this.b = b; }
        String label() { return "pair:" + a + "/" + b; }
    }

    static final class Mixed {
        private final int n;
        private final String s;
        Mixed(int n, String s) { this.n = n; this.s = s; }
        String label() { return "mixed:" + n + ":" + s; }
    }

    static final class Holder {
        private final String[] arr;
        Holder(String[] arr) { this.arr = arr; }
        String label() { return "holder:" + String.join("|", arr); }
    }

    public static void main(String[] args) {
        System.out.println("noArg=" + noArg());
        System.out.println("intArg=" + intArg(5));
        System.out.println("arrayArg=" + arrayArg(new char[]{'a', 'b'}));
        System.out.println("objectArrayArg=" + objectArrayArg(new String[]{"x", "y"}));
        System.out.println("staticObjectArg=" + staticObjectArg("s"));
        System.out.println("objectArg=" + objectArg("hi"));
        System.out.println("twoObjectArgs=" + twoObjectArgs("p", "q"));
        System.out.println("mixedArgs=" + mixedArgs(3, "z"));
    }
}
