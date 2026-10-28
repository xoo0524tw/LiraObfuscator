package bench;

import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;

@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(3)
public class P2Benchmark {
    @Param({"tiny", "loop", "invoke", "array", "strings", "authorization", "exceptions", "immediates",
        "stub", "invokeOnly", "fieldOnly", "invokeField", "recursion", "callback", "exceptionFinally", "shape", "cold"})
    public String workload;
    @Param({"16"}) public int depth;
    @Param({"1"}) public int sites;
    @Param({"1"}) public int polymorphism;
    @Param({"8"}) public int shape;
    private P2State state;
    private int index;
    @Setup(Level.Trial) public void setup() {
        state = new P2State(depth, sites, polymorphism, shape);
        for (int i = 0; i < 1024; i++) state.verify(workload, i);
    }
    @Benchmark public long execute() { return state.run(workload, index++); }
}
