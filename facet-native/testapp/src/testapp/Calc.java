package testapp;
public class Calc {
    public static long mix(long a, long b) { long r = a; r ^= b << 13; r *= 0x5DEECE66DL; r += (a >> 7) ^ (b >>> 3); return r ^ (r >>> 32); }
    public static int safeDiv(int a, int b) { try { return a / b; } catch (ArithmeticException e) { return -1; } }
    public static double clamp(double x) { if (x != x) return 0; return x < -100 ? -100 : (x > 100 ? 100 : x); }
    public static int sw(int x) { switch (x) { case 1: return 10; case 5: return 50; case 9: return 90; default: return 0; } }
    public static int lk(String s) { switch (s) { case "a": return 1; case "bb": return 2; default: return 3; } }
    public static long fib(long n) { return n < 2 ? n : fib(n - 1) + fib(n - 2); }
    public static float fops(float a, float b) { return (a * b + a / b - a % b) / (a - b + 7.0f); }
}
