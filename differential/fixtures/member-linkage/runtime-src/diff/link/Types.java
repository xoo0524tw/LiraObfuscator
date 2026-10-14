package diff.link;
public class Types {
    public static class Parent { public static int same = 51; }
    public static class Child extends Parent { public static String same = "different descriptor"; }
    public interface Root { default int answer() { return 0; } }
    public interface Left extends Root { default int answer() { return 1; } }
    public interface Right extends Root { default int answer() { return 2; } }
    public interface Vanishing { int answer(); }
    // Leave the old, valid Diamond and FormerDefault class files in place.
}
