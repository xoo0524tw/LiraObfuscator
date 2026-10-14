package diff;

public class InterfaceCaller {
    public interface Root { default int base() { return 40; } }
    public interface Child extends Root {
        default int call() { return Root.super.base() + 2; }
        static int number() { return 43; }
    }
    public static class Impl implements Child {}
    public static void main(String[] args) { System.out.println(new Impl().call() + ":" + Child.number()); }
}
