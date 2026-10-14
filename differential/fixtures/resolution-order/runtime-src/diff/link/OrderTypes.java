package diff.link;
public class OrderTypes {
    public static class Changed { public long field; public int value(int n) { return 3; } }
    public static class Hidden { private int field; private int value() { return 4; } }
    public abstract static class Made { public Made(int n) {} }
}
