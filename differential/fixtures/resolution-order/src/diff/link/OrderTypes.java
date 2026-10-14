package diff.link;
public class OrderTypes {
    public static class Changed { public int field; public int value() { return 3; } }
    public static class Hidden { public int field; public int value() { return 4; } }
    public static class Made { public Made(int n) {} }
}
