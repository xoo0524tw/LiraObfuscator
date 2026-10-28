package sub;

public class Sub extends base.Base {
    public static int call(Sub receiver) { return receiver.value(); }
    public static int get(Sub receiver) { return receiver.number; }
    public static void put(Sub receiver, int value) { receiver.number = value; }

    public static void main(String[] args) {
        Sub receiver = new Sub();
        System.out.println("call=" + call(receiver));
        System.out.println("get=" + get(receiver));
        put(receiver, 19);
        System.out.println("put=" + get(receiver));
        try { call(null); throw new AssertionError("missing null failure"); }
        catch (NullPointerException expected) { System.out.println("null-call"); }
        try { get(null); throw new AssertionError("missing null failure"); }
        catch (NullPointerException expected) { System.out.println("null-get"); }
        try { put(null, 3); throw new AssertionError("missing null failure"); }
        catch (NullPointerException expected) { System.out.println("null-put"); }
    }
}
