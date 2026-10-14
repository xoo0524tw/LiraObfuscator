package diff;

public class MemberResolution {
    static final StringBuilder TRACE = new StringBuilder();
    static int init(String name, int value) { TRACE.append(name); return value; }
    interface Field { int VALUE = init("I", 42); }
    static class Base { static int BASE = init("B", 51); }
    static class Fields extends Base implements Field { static { TRACE.append("C"); } }
    interface Root { default int answer() { return 43; } }
    interface Left extends Root {}
    interface Right extends Root {}
    interface Diamond extends Left, Right {}
    static class Impl implements Diamond {}
    interface Specific extends Root { default int answer() { return 44; } }
    static class MostSpecific implements Root, Specific {}
    static class Override extends MostSpecific { public int answer() { return 45; } }
    interface ObjectView { String toString(); }
    static class ObjectImpl implements ObjectView { public String toString() { return "object"; } }
    static class Overloads {
        String name(int n) { return "int"; }
        String name(String n) { return "string"; }
    }
    interface Covariant { Object value(); }
    static class CovariantImpl implements Covariant { public String value() { return "covariant"; } }
    static int interfaceField() { return Fields.VALUE; }
    static int superclassField() { return Fields.BASE; }
    static int inheritedDefault() { return new Impl().answer(); }
    static int specific() { return new MostSpecific().answer(); }
    static int override() { MostSpecific obj = new Override(); return obj.answer(); }
    static String objectMethod(ObjectView obj) { return obj.toString(); }
    static String overloads(Overloads obj) { return obj.name(1) + ":" + obj.name("s"); }
    static Object covariant(Covariant obj) { return obj.value(); }
    public static void main(String[] args) {
        System.out.println("field=" + interfaceField() + ":" + TRACE);
        System.out.println("base=" + superclassField() + ":" + TRACE);
        System.out.println("default=" + inheritedDefault());
        System.out.println("specific=" + specific() + ",override=" + override());
        System.out.println("object=" + objectMethod(new ObjectImpl()));
        System.out.println("overloads=" + overloads(new Overloads()));
        System.out.println("covariant=" + covariant(new CovariantImpl()));
    }
}
