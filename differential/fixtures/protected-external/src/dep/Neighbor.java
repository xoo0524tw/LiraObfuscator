package dep;

/** Same runtime package as dep.Base without any subclass relation: same-package
 *  protected access is legal through the symbolic owner receiver, and must not be
 *  narrowed to the caller receiver shape. */
public class Neighbor {
    public static int readField(Base b) { return b.value; }
    public static int writeField(Base b, int v) { b.value = v; return b.value; }
    public static int callAnswer(Base b) { return b.answer(); }
}
