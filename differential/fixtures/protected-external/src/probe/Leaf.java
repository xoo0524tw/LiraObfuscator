package probe;

/** Cross-package subclass. javac emits super references with dep/Middle as the
 *  symbolic owner while the members are declared in dep.Base; the erased bridges
 *  must reproduce the original verifier receiver (probe/Leaf) instead of the
 *  symbolic owner (R10 protected-inherited-owner). openSuper and openMiddle reach
 *  the same symbolic reference through two different verifier receiver shapes, so
 *  the target cannot be shared by one receiver cast. */
public class Leaf extends dep.Middle {
    public int superField() { return super.value; }
    public int superFieldWrite(int v) { super.value = v; return super.value; }
    public int superMethod() { return super.answer(); }
    public int openSuper() { return super.open; }
    public int openMiddle() { dep.Middle m = this; return m.open; }
}
