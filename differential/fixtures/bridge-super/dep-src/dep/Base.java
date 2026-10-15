package dep;
public class Base {
    protected int answer = 9;
    protected int answer() { return answer; }
    public int pub() { return 5; }
    private int priv() { return 6; }
    public int callPriv() { return priv(); }
}
