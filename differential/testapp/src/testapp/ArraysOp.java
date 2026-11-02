package testapp;
public class ArraysOp {
    public static int sum(byte[] a) { int s = 0; for (int i = 0; i < a.length; i++) s += a[i]; return s; }
    public static int[] iota(int n) { int[] a = new int[n]; for (int i = 0; i < n; i++) a[i] = i * 3; return a; }
    public static int[][] grid(int r, int c) { int[][] g = new int[r][c]; for (int i = 0; i < r; i++) for (int j = 0; j < c; j++) g[i][j] = i * j; return g; }
    public static Object pick(Object[] a, int i) { return a[i]; }
    public static boolean[] flags(int n) { boolean[] f = new boolean[n]; f[0] = true; return f; }
    public static long total(long[] a) { long t = 0; for (int i = 0; i < a.length; i++) t += a[i]; return t; }
    public static char[] upper(char[] c) { char[] r = new char[c.length]; for (int i = 0; i < c.length; i++) r[i] = (char) (c[i] - 32); return r; }
}
