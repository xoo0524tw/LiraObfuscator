package bench;

import benchpayload.Kernel;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;

@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(3)
@Threads(1)
@State(Scope.Thread)
public class ProtectionBenchmark {
    public long[] seeds;
    public int[] numbers;
    public int[][] arrays;
    public String[] tokens;
    public int[] expected;
    private int index;

    @Setup(Level.Trial)
    public void setup() {
        prepareData();
        // Initialize the DLL, pool, MethodHandles and all cases outside measurement.
        for (int i = 0; i < 1024; i++) {
            Kernel.tiny(seeds[i], numbers[i]); Kernel.loop(seeds[i], 64);
            Kernel.invoke(seeds[i], seeds[(i + 1) & 1023]); Kernel.array(arrays[i], numbers[i]);
            Kernel.strings(tokens[i], numbers[i]); Kernel.authorization(tokens[i], seeds[i], expected[i]);
            Kernel.exceptions(numbers[i], (i & 15) == 0 ? 0 : 3);
        }
    }

    protected void prepareData() {
        Random random = new Random(20261012L);
        seeds = new long[1024]; numbers = new int[1024];
        arrays = new int[1024][64]; tokens = new String[1024]; expected = new int[1024];
        for (int i = 0; i < 1024; i++) {
            seeds[i] = random.nextLong(); numbers[i] = random.nextInt();
            for (int j = 0; j < 64; j++) arrays[i][j] = random.nextInt();
            StringBuilder text = new StringBuilder(32);
            for (int j = 0; j < 32; j++) text.append((char) ('a' + random.nextInt(26)));
            tokens[i] = text.toString();
            long h = seeds[i] ^ 0x6A09E667F3BCC909L;
            for (int j = 0; j < tokens[i].length(); j++) {
                h = (h ^ tokens[i].charAt(j)) * 0x100000001B3L; h ^= h >>> 29;
            }
            expected[i] = (int) (h ^ (h >>> 32)) ^ ((i & 1) == 0 ? 0 : 1);
        }
    }

    @Benchmark public long tiny() { int i = index++ & 1023; return Kernel.tiny(seeds[i], numbers[i]); }
    @Benchmark public long loop() { int i = index++ & 1023; return Kernel.loop(seeds[i], 64); }
    @Benchmark public long invoke() { int i = index++ & 1023; return Kernel.invoke(seeds[i], seeds[(i + 1) & 1023]); }
    @Benchmark public long array() { int i = index++ & 1023; return Kernel.array(arrays[i], numbers[i]); }
    @Benchmark public String strings() { int i = index++ & 1023; return Kernel.strings(tokens[i], numbers[i]); }
    @Benchmark public boolean authorization() { int i = index++ & 1023; return Kernel.authorization(tokens[i], seeds[i], expected[i]); }
    @Benchmark public int exceptions() { int i = index++ & 1023; return Kernel.exceptions(numbers[i], (i & 15) == 0 ? 0 : 3); }
}
