package diff;
import diff.link.OrderTypes;

public class ResolutionOrder {
    static String trace = "";
    static int side() { trace += "A"; return 7; }
    static class PassiveError extends RuntimeException { static { trace += "E"; } }
    static class Parent { public int field; public int value() { return 2; } }
    static class Child extends Parent { static { trace += "C"; } }
    static class Bad { static { if (side() == 7) throw new RuntimeException("init"); } Bad(int x) {} }
    public static int missingField() { return ((OrderTypes.Changed)null).field; }
    public static int missingMethod() { return ((OrderTypes.Changed)null).value(); }
    public static int hiddenField() { return ((OrderTypes.Hidden)null).field; }
    public static int hiddenMethod() { return ((OrderTypes.Hidden)null).value(); }
    public static Object abstractNew() { return new OrderTypes.Made(side()); }
    public static Object failingNew() { return new Bad(side()); }
    public static int passiveField() { return ((Child)null).field; }
    public static int passiveCall() { return ((Child)null).value(); }
    public static int catchPassive() {
        try { throw new IllegalStateException("original"); }
        catch (PassiveError e) { return -1; }
        catch (IllegalStateException e) { return 9; }
        finally { trace += "F"; }
    }
    static void run(int n) {
        trace = "";
        try {
            Object v;
            switch(n) {
                case 0: v = missingField(); break; case 1: v = missingMethod(); break;
                case 2: v = hiddenField(); break; case 3: v = hiddenMethod(); break;
                case 4: v = abstractNew(); break; case 5: v = failingNew(); break;
                case 6: v = passiveField(); break; case 7: v = passiveCall(); break;
                default: v = catchPassive(); break;
            }
            System.out.println(n + ":" + v + ":" + trace);
        } catch(Throwable e) { System.out.println(n + ":" + e.getClass().getName() + ":" + trace); }
    }
    public static void main(String[] args) { for(int i=0;i<9;i++) run(i); run(5); }
}
