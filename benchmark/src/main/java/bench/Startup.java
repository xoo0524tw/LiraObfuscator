package bench;
import benchpayload.Kernel;
public final class Startup {
    public static void main(String[] args) {
        long start = System.nanoTime();
        long result = Kernel.tiny(123456789L, 42);
        System.out.println("FIRST_CALL_NS=" + (System.nanoTime() - start) + " RESULT=" + result);
    }
}
