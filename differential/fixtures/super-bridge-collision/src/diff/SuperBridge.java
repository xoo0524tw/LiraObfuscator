package diff;

/**
 * VmRewriter.addBridges keys its installed set on bridgeName + desc only
 * (VmRewriter.java:315 `String key = b[3] + "#" + b[2]`). Lifter numbers bridges per
 * VmMethod (`"v$" + out.superBridges.size()`, Lifter.java:1077), so the first super call in
 * every converted method is named v$0. Two converted methods in the same class that call
 * different super methods with the same descriptor therefore produce the same key: the
 * second bridge is dropped, but its VM program still calls owner#v$0#desc, which now runs
 * the first method's target.
 */
public class SuperBridge {
    static class Base {
        String alpha() { return "base-alpha"; }
        String beta() { return "base-beta"; }
    }

    static class Sub extends Base {
        String alpha() { return "sub-alpha"; }
        String beta() { return "sub-beta"; }

        String useAlpha() { return super.alpha(); }
        String useBeta() { return super.beta(); }
    }

    /** Control: same collision shape, but only one method is selected. */
    static class Solo extends Base {
        String beta() { return "solo-beta"; }
        String useBeta() { return super.beta(); }
    }

    public static void main(String[] args) {
        Sub s = new Sub();
        System.out.println("useAlpha=" + s.useAlpha());
        System.out.println("useBeta=" + s.useBeta());
        System.out.println("soloBeta=" + new Solo().useBeta());
    }
}
