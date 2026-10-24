package diff;

public class TypedInterfaceCaller {
    public interface Greeter { default int base() { return 40; } }
    public interface Service extends Greeter {
        default int call() { return base() + 2; }
        static int number() { return 43; }
        static int combined(int x) { return number() + x; }
    }
    public static class Impl implements Service {}
    public static void main(String[] args) {
        Service s = new Impl();
        System.out.println(s.call() + ":" + Service.combined(7));
    }
}
