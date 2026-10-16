package pr;

/** Drives every protected-external case; the unmodified plain run is the oracle.
 *  Exception sites print only the exception class name so Java 8 and 17 helpful-NPE
 *  message differences cannot mask a mismatch. callOrdered/putOrdered pass a null
 *  receiver with a throwing argument: the argument side effect must happen before
 *  any receiver use, so the outcome is the ArithmeticException, never an NPE. */
public class Main {
    interface Run { int run(); }
    static String safe(Run r) {
        try { return String.valueOf(r.run()); }
        catch (Throwable t) { return t.getClass().getName(); }
    }
    public static void main(String[] args) {
        dep.Base base = new dep.Base();
        System.out.println("fieldGet=" + safe(() -> dep.Child.fieldGet(base)));
        System.out.println("virtualCall=" + safe(() -> dep.Child.virtualCall(base)));
        System.out.println("fieldPut=" + safe(() -> dep.Child.fieldPut(base)));
        System.out.println("callOrdered=" + safe(() -> dep.Child.callOrdered(null)));
        System.out.println("putOrdered=" + safe(() -> dep.Child.putOrdered(null)));
        System.out.println("nullGet=" + safe(dep.Child::nullGet));
        System.out.println("nullVirtual=" + safe(dep.Child::nullVirtual));        System.out.println("neighborRead=" + safe(() -> dep.Neighbor.readField(base)));
        System.out.println("neighborWrite=" + safe(() -> dep.Neighbor.writeField(base, 21)));
        System.out.println("neighborCall=" + safe(() -> dep.Neighbor.callAnswer(base)));
        probe.Leaf leaf = new probe.Leaf();
        System.out.println("superField=" + safe(leaf::superField));
        System.out.println("superFieldWrite=" + safe(() -> leaf.superFieldWrite(5)));
        System.out.println("superMethod=" + safe(leaf::superMethod));
        System.out.println("openSuper=" + safe(leaf::openSuper));
        System.out.println("openMiddle=" + safe(() -> leaf.openMiddle(new dep.Middle())));
    }
}
