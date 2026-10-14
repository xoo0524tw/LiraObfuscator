package diff.link;
public class Types {
    public static class Parent { public static int same = 51; }
    public static class Child extends Parent { public static int same = 41; }
    public interface Root { default int answer() { return 0; } }
    public interface Left extends Root { default int answer() { return 1; } }
    public interface Right extends Root {}
    public static class Diamond implements Left, Right {}
    public interface Vanishing { default int answer() { return 7; } }
    public static class FormerDefault implements Vanishing {}
}
