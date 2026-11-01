package testapp;
@net.allenpixel.obfuscator.annotation.Virtualize
public class Calc {
    public static long mix(long a, long b) { long r = a; r ^= b << 13; r *= 0x5DEECE66DL; r += (a >> 7) ^ (b >>> 3); return r ^ (r >>> 32); }
    @net.allenpixel.obfuscator.annotation.DoNotVirtualize
    public static long benchMix(int iters, long seed) { long acc = seed; for (int i = 0; i < iters; i++) acc = mix(acc, i); return acc; }
    public static int safeDiv(int a, int b) { try { return a / b; } catch (ArithmeticException e) { return -1; } }
    public static double clamp(double x) { if (x != x) return 0; return x < -100 ? -100 : (x > 100 ? 100 : x); }
    public static int sw(int x) { switch (x) { case 1: return 10; case 5: return 50; case 9: return 90; default: return 0; } }
    public static int lk(String s) { switch (s) { case "a": return 1; case "bb": return 2; default: return 3; } }
    public static long fib(long n) { return n < 2 ? n : fib(n - 1) + fib(n - 2); }
    public static float fops(float a, float b) { return (a * b + a / b - a % b) / (a - b + 7.0f); }
    public static int syncSum(int n) { synchronized (Calc.class) { int s = 0; for (int i = 0; i < n; i++) s += i * 3; return s; } }
    public static int boolPick(boolean b) { return b ? 1 : 2; }
    public static String ternary(String rel, boolean pub) { return "V" + (pub ? " (" + rel + ")" : ""); }
    public static String repeatUse(String s) { return "A" + s + "B" + s + "C" + s; }
    public static int slotFlip(int n) {
        int t = 0;
        {
            int a = 1, b = 2, c = 3, d = 4, e = 5;
            t = a + b + c + d + e + n;
        }
        {
            Object a = t, b = n, c = t, d = n, e = t;
            t += String.valueOf(a).length() + String.valueOf(b).length()
                    + String.valueOf(c).length() + String.valueOf(d).length()
                    + ((Integer) e).intValue();
        }
        return t;
    }
    public static String garble(String s, int k) {
        char[] c = s.toCharArray();
        for (int i = 0; i < c.length; i++) c[i] = (char) (c[i] ^ (k + i * 31));
        return new String(c);
    }
    @net.allenpixel.obfuscator.annotation.DoNotVirtualize
    public static long benchPlain(int iters, long seed) {
        long acc = seed;
        for (int i = 0; i < iters; i++) { long r = acc; r ^= i << 13; r *= 0x5DEECE66DL; r += (acc >> 7) ^ (i >>> 3); acc = r ^ (r >>> 32); }
        return acc;
    }
}
