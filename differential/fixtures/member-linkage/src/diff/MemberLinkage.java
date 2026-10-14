package diff;
import diff.link.Library;
import diff.link.Types;

public class MemberLinkage {
    public static int marker() { return 7; }
    static int missingField() { return Library.absent; }
    static int missingMethod() { return Library.missing(); }
    static int fieldKind() { return Library.fieldKind; }
    static int methodKind() { return Library.methodKind(); }
    static int fieldAccess() { return Library.fieldAccess; }
    static int methodAccess() { return Library.methodAccess(); }
    static int descriptor() { return Types.Child.same; }
    static int conflict(Types.Diamond obj) { return obj.answer(); }
    static int abstractTarget(Types.FormerDefault obj) { return obj.answer(); }
    interface Test { int run(); }
    static void print(String label, Test test) {
        try { System.out.println(label + "=" + test.run()); }
        catch (Throwable t) { System.out.println(label + "=" + t.getClass().getName()); }
    }
    public static void main(String[] args) {
        print("missing-field", new Test() { public int run() { return missingField(); } });
        print("missing-method", new Test() { public int run() { return missingMethod(); } });
        print("field-kind", new Test() { public int run() { return fieldKind(); } });
        print("method-kind", new Test() { public int run() { return methodKind(); } });
        print("field-access", new Test() { public int run() { return fieldAccess(); } });
        print("method-access", new Test() { public int run() { return methodAccess(); } });
        print("descriptor", new Test() { public int run() { return descriptor(); } });
        print("conflict", new Test() { public int run() { return conflict(new Types.Diamond()); } });
        print("abstract", new Test() { public int run() { return abstractTarget(new Types.FormerDefault()); } });
    }
}
