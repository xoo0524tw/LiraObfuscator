package diff;

public class SuperRetarget {
    static class Base {
        String alpha() { return "A"; }
        String beta() { return "B"; }
        String gamma() { return "G"; }
    }
    static class Sub extends Base {
        private String v$0() { return "existing0"; }
        private String v$2() { return "existing2"; }
        String warm() { return super.gamma(); }
        String both() { return super.alpha() + ":" + super.beta() + ":" + super.alpha(); }
        String again() { return super.beta() + ":" + super.gamma(); }
        String existing() { return v$0() + ":" + v$2(); }
    }
    static class Bare extends Base {
        String warm() { return super.gamma(); }
        String both() { return super.alpha() + ":" + super.beta(); }
    }
    public static void main(String[] args) {
        Bare b = new Bare();
        System.out.println(b.warm());
        System.out.println(b.both());
        Sub s = new Sub();
        System.out.println(s.warm());
        System.out.println(s.both());
        System.out.println(s.again());
        System.out.println(s.existing());
    }
}
