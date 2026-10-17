package probe;
public class Worker {
    public Missing field;
    public Worker(Missing unused) {}
    public static int probe() { return 42; }
    public static Missing unused() { return null; }
    public static void unusedParameter(Missing value) {}
}
