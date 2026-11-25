package diff;

public final class LifterEdgeSemantics {
    static boolean staticFlag;
    boolean instanceFlag;

    static double doubleOne(double x) {
        return x + 1.0;
    }

    static int ldcFoldLocal0(int x) {
        return x + 100000;
    }

    static int dupFold(int x) {
        return (5 + x) * 5; // Replaced by Generate with iconst_5; dup; iload_0; iadd; imul
    }

    static int swapBranch(int a, int b, int cond) {
        return cond == 0 ? (a * 100 + b) : (a * 10 + b); // Replaced by Generate with swap + ifeq join moves
    }

    static int swapSwitch(int a, int b, int k) {
        return k == 0 ? (a + 10) : (b + 20); // Replaced by Generate with swap + tableswitch
    }

    static boolean boolMask(LifterEdgeSemantics box, int v) {
        staticFlag = (v & 1) != 0;
        box.instanceFlag = (v & 1) != 0;
        return (v & 1) != 0; // Replaced by Generate with raw int -> boolean field/return
    }

    static long minLiterals() {
        return ((long) Integer.MIN_VALUE) ^ Long.MIN_VALUE;
    }

    public static void main(String[] args) {
        System.out.println("doubleOne=" + doubleOne(2.5) + "," + doubleOne(-1.0));
        System.out.println("ldcFold=" + ldcFoldLocal0(7) + "," + ldcFoldLocal0(-100000));
        System.out.println("dupFold=" + dupFold(3) + "," + dupFold(-5));
        System.out.println("swapBranch=" + swapBranch(3, 7, 0) + "," + swapBranch(3, 7, 1));
        System.out.println("swapSwitch=" + swapSwitch(4, 9, 0) + "," + swapSwitch(4, 9, 1));
        LifterEdgeSemantics box = new LifterEdgeSemantics();
        StringBuilder sb = new StringBuilder("boolMask=");
        for (int v : new int[]{0, 1, 2, -1}) {
            boolean ret = boolMask(box, v);
            sb.append(ret).append(':').append(staticFlag).append(':').append(box.instanceFlag).append(';');
        }
        System.out.println(sb);
        System.out.println("minLiterals=" + minLiterals());
    }
}
