package diff;
public class Library {
    public static Opt field;
    public static int counter;
    public static Opt value() { return null; }
    public static Opt withSideEffect() { counter++; return null; }
    public static String useParam(Opt o) { return o == null ? "null" : "obj"; }
    public Opt ivalue() { return null; }
    public String itake(Opt o) { return o == null ? "null" : "obj"; }
}
