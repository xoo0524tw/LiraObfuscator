package bench;
import benchpayload.ImmediateKernel;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class ImmediateBenchmark {
    public int[] inputs;
    private int index;
    @Setup public void setup() {
        Random random = new Random(20261012L); inputs = new int[1024];
        for (int i=0;i<inputs.length;i++) { inputs[i]=random.nextInt(); ImmediateKernel.immediates(inputs[i],64); }
    }
    @Benchmark public int immediates() { return ImmediateKernel.immediates(inputs[index++ & 1023],64); }
}
