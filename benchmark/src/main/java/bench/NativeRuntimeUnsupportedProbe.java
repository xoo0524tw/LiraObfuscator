package bench;
import benchpayload.Kernel;

/** Record known native-runtime call limitations; not a performance measurement. */
public final class NativeRuntimeUnsupportedProbe {
    public static void main(String[] args) {
        int failures=0;
        for(String name:new String[]{"invoke","strings","authorization"}) {
            try {
                if(name.equals("invoke")) Kernel.invoke(123L,456L);
                else if(name.equals("strings")) Kernel.strings("abcd",7);
                else Kernel.authorization("abcd",123L,0);
                System.out.println(name+": completed");
            } catch(Throwable error) {
                failures++;
                System.out.println(name+": "+error.getClass().getName()+": "+error.getMessage());
            }
        }
        System.out.println("UNSUPPORTED_CASES="+failures);
    }
}
