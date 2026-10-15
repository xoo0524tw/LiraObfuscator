package diff.link;
class HiddenTarget {
    static { diff.ConstructorAccess.effects+=100; }
    public HiddenTarget(int n) {}
}
