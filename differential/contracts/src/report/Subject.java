package report;
import java.util.function.IntSupplier;
public class Subject {
    @Mark public static int ok() { Object value="fixture"; return ((String)value).length(); }
    @Mark public static synchronized int locked() { return 8; }
    @Mark public static int dynamic() { IntSupplier supplier = () -> 9; return supplier.getAsInt(); }
    @Mark public static Class<?> sensitive() throws Exception { return Class.forName("java.lang.String"); }
    public static void main(String[] args) throws Exception {
        System.out.println(ok() + ":" + locked() + ":" + dynamic() + ":" + sensitive().getName());
    }
}
