package bench;
import benchpayload.Kernel;
import org.openjdk.jmh.annotations.*;

/** Only paths the nativeized VM can execute without signature-polymorphic invokes. */
@State(Scope.Thread)
public class NativeArithmeticBenchmark extends ProtectionBenchmark {
    @Override @Setup(Level.Trial) public void setup() {
        prepareData();
        for(int i=0;i<1024;i++) {
            Kernel.tiny(seeds[i],numbers[i]); Kernel.loop(seeds[i],64);
            Kernel.array(arrays[i],numbers[i]); Kernel.exceptions(numbers[i],(i&15)==0?0:3);
        }
    }
}
