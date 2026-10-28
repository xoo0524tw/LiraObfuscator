package bench;

import benchpayload.ImmediateKernel;
import benchpayload.Kernel;
import benchpayload.P2Kernel;

/** Shared deterministic inputs and an untransformed, independently evaluated oracle. */
public final class P2State {
    public static final String[] WORKLOADS = {"tiny", "loop", "invoke", "array", "strings",
        "authorization", "exceptions", "immediates", "stub", "invokeOnly", "fieldOnly",
        "invokeField", "recursion", "callback", "exceptionFinally", "shape", "cold"};
    final P2Kernel.Cell cell = new P2Kernel.Cell();
    final P2Kernel.Cell[] cells;
    final P2Kernel.Operation[] operations = {new P2Kernel.Add(), new P2Kernel.Xor()};
    final int[] array = new int[64];
    final int[] authorizationExpected = new int[1024];
    final int depth, sites, polymorphism;
    final String token = "abcdefghijklmnopqrstuvwxyz012345";
    public volatile Object referenceSink;

    public P2State(int depth, int sites, int polymorphism, int shape) {
        if (depth < 0 || depth > 128 || sites < 1 || sites > 4 || polymorphism < 1
                || polymorphism > 2 || shape < 4 || shape > 8192) throw new IllegalArgumentException("parameters");
        this.depth = depth; this.sites = sites; this.polymorphism = polymorphism;
        cells = new P2Kernel.Cell[shape];
        for (int i = 0; i < shape; i++) { cells[i] = new P2Kernel.Cell(); cells[i].word = i; }
        for (int i = 0; i < array.length; i++) array[i] = i * 17 - 100;
        for (int i = 0; i < authorizationExpected.length; i++) authorizationExpected[i] = authExpected(input(i)) ^ (i & 1);
    }
    static long input(int i) { return (i & 1023) * 0x5DEECE66DL ^ 0x123456789ABL; }
    static int number(int i) { return (i & 1023) * 7919 - 4000000; }
    static long mix(long a, long b) { return ((a ^ b) * 0x5DEECE66DL) ^ (a >>> 19); }
    long operation(long value, int i) { return i % polymorphism == 0 ? value + 7 : value ^ 31; }
    int authExpected(long value) {
        long hash = value ^ 0x6A09E667F3BCC909L;
        for (int j = 0; j < token.length(); j++) { hash = (hash ^ token.charAt(j)) * 0x100000001B3L; hash ^= hash >>> 29; }
        return (int)(hash ^ (hash >>> 32));
    }
    public long run(String workload, int index) {
        int i = index & 1023, n = number(i); long x = input(i);
        P2Kernel.Operation op = operations[i % polymorphism];
        switch (workload) {
            case "tiny": return Kernel.tiny(x, n);
            case "loop": return Kernel.loop(x, 64);
            case "invoke": return Kernel.invoke(x, input(i + 1));
            case "array": return Kernel.array(array, n);
            case "strings": {
                String result = Kernel.strings(token, n); referenceSink = result;
                return result.hashCode();
            }
            case "authorization": return Kernel.authorization(token, x, authorizationExpected[i]) ? 1 : 0;
            case "exceptions": return Kernel.exceptions(n, (i & 15) == 0 ? 0 : 3);
            case "immediates": return ImmediateKernel.immediates(n, 64);
            case "stub": return P2Kernel.stub(x);
            case "invokeOnly": return P2Kernel.invokeOnly(op, x, sites);
            case "fieldOnly": return P2Kernel.fieldOnly(cell, x);
            case "invokeField": return P2Kernel.invokeField(cell, op, x);
            case "recursion": return P2Kernel.recursion(x, depth);
            case "callback": return P2Kernel.callback(x, depth);
            case "exceptionFinally": return P2Kernel.exceptionFinally(cell, n, (i & 15) == 0 ? 0 : 3);
            case "shape": return P2Kernel.shape(x, cells);
            case "cold": return P2Kernel.cold(x);
            default: throw new IllegalArgumentException(workload);
        }
    }
    String expectedString(int i) {
        char[] chars = token.toCharArray();
        for (int j = 0; j < chars.length; j++) chars[j] = (char)(chars[j] ^ (number(i) + j * 31));
        return new String(chars);
    }
    public long expected(String workload, int index) {
        int i = index & 1023, n = number(i); long x = input(i), value;
        switch (workload) {
            case "tiny": value = (x ^ ((long)n << 13)) * 0x5DEECE66DL + ((x >> 7) ^ ((long)n >>> 3)); return value ^ (value >>> 32);
            case "loop": value = x; for (int j = 0; j < 64; j++) { value ^= (long)j << 13; value *= 0x5DEECE66DL; value += (x >> 7) ^ (value >>> 3); value ^= value >>> 32; } return value;
            case "invoke": return mix(mix(x, input(i + 1)), x ^ input(i + 1));
            case "array": value = n; for (int j = 0; j < 64; j++) value += (long)array[j] * (j + 1); return value ^ (value >>> 17);
            case "strings": return expectedString(i).hashCode();
            case "authorization": return 1 - (i & 1);
            case "exceptions": return (i & 15) == 0 ? n ^ 0x5A5A5A5A : n / 3;
            case "immediates": for (int j = 0; j < 64; j++) { n = (n * 31 + 17) ^ (n >>> 5); n = (n << 3) - 11; if ((n & 31) == 5) n += 13; } return n;
            case "stub": return x;
            case "invokeOnly": for (int j = 0; j < sites; j++) x = operation(x, i); return x;
            case "fieldOnly": return x + 4;
            case "invokeField": return operation(operation(x, i), i);
            case "recursion": case "callback": return (depth + 1L) * x + 3L * depth * (depth + 1L) / 2;
            case "exceptionFinally": return ((i & 15) == 0 ? n ^ 0x5A5A5A5A : n / 3) + n + 17L;
            case "shape": return x + 6 + cells.length;
            case "cold": return x * 3 + 37;
            default: throw new IllegalArgumentException(workload);
        }
    }
    public void verify(String workload, int i) {
        long actual = run(workload, i), expected = expected(workload, i);
        if (actual != expected) throw new AssertionError(workload + " case=" + i + " expected=" + expected + " actual=" + actual);
        if (workload.equals("strings") && !expectedString(i).equals(referenceSink)) throw new AssertionError("UTF-16 mismatch");
        if (workload.equals("fieldOnly") && (cell.word != input(i) || cell.published != input(i) + 3 || cell.reference != cell)) throw new AssertionError("field side effects");
        if (workload.equals("exceptionFinally") && cell.word != number(i) + 17L) throw new AssertionError("finally side effects");
    }
}
