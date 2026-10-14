package diff;
import java.lang.invoke.MethodHandles;
public class CallerSensitive {
    static String caller() { return MethodHandles.lookup().lookupClass().getName(); }
    public static void main(String[] args) { System.out.println(caller()); }
}
