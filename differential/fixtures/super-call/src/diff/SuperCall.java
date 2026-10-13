package diff;

/** Isa declares CALL_SUPER as its own invoke kind. A handle built by unreflecting a
 *  java.lang.reflect.Method dispatches virtually, so super.m() would reach the override
 *  instead of the superclass body. */
public class SuperCall {
    static class Base {
        String who() { return "base"; }
        String depth() { return "base-depth"; }
    }

    static class Sub extends Base {
        String who() { return "sub"; }
        String viaSuper() { return super.who(); }
        String viaThis() { return this.who(); }
    }

    /** depth() overrides and calls super.depth() from inside the override, so a virtual
     *  handle recurses until the stack overflows instead of returning. */
    static class Rec extends Base {
        String depth() { return "rec+" + super.depth(); }
        String viaSuper() { return super.depth(); }
    }

    public static void main(String[] args) {
        Sub s = new Sub();
        System.out.println("viaSuper=" + s.viaSuper());
        System.out.println("viaThis=" + s.viaThis());
        try {
            System.out.println("recViaSuper=" + new Rec().viaSuper());
        } catch (StackOverflowError e) {
            System.out.println("recViaSuper=StackOverflowError");
        }
    }
}
