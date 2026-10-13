package bench;
import benchpayload.ImmediateKernel;
public final class ImmediateStartup {
    public static void main(String[] args) {
        long start=System.nanoTime(); int result=ImmediateKernel.immediates(123456789,64);
        System.out.println("FIRST_CALL_NS="+(System.nanoTime()-start)+" RESULT="+result);
    }
}
