package bench;

import benchpayload.Kernel;
import java.security.MessageDigest;
import java.security.DigestOutputStream;
import java.io.DataOutputStream;
import java.io.OutputStream;

/** Compare this digest with the plain jar before admitting a variant to measurement. */
public final class Verify {
    public static void main(String[] args) throws Exception {
        ProtectionBenchmark state = new ProtectionBenchmark(); state.setup();
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        DataOutputStream results = new DataOutputStream(new DigestOutputStream(new OutputStream() {
            @Override public void write(int value) { }
        }, digest));
        int trueCount = 0;
        for (int i = 0; i < 1024; i++) {
            long seed = state.seeds[i]; int n = state.numbers[i];
            boolean auth = Kernel.authorization(state.tokens[i], seed, state.expected[i]);
            if (auth) trueCount++;
            results.writeLong(Kernel.tiny(seed, n)); results.writeLong(Kernel.loop(seed, 64));
            results.writeLong(Kernel.invoke(seed, state.seeds[(i + 1) & 1023]));
            results.writeLong(Kernel.array(state.arrays[i], n));
            String transformed = Kernel.strings(state.tokens[i], n);
            results.writeInt(transformed.length());
            // Preserve every UTF-16 code unit, including unpaired surrogates produced
            // by this XOR transform. UTF-8 replacement would hide some mismatches.
            results.writeChars(transformed);
            results.writeBoolean(auth);
            results.writeInt(Kernel.exceptions(n, (i & 15) == 0 ? 0 : 3));
        }
        if (trueCount != 512) throw new AssertionError("authorization true count: " + trueCount);
        StringBuilder hex = new StringBuilder(); for (byte b : digest.digest()) hex.append(String.format("%02x", b & 255));
        System.out.println("VERIFY cases=7168 authTrue=" + trueCount + " sha256=" + hex);
    }
}
