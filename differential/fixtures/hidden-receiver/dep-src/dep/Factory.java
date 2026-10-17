package dep;
public class Factory {
    public static Hidden make() { return new Hidden(); }
    public static Hidden nil() { return null; }
}
class Hidden extends Base {}
