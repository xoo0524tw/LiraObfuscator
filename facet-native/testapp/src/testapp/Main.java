package testapp;
public class Main {
    public static void main(String[] args) {
        System.out.println("CHECK mix " + Calc.mix(0x12345678L, 0x9abcdef0L));
        System.out.println("CHECK safeDiv " + Calc.safeDiv(10, 3) + " " + Calc.safeDiv(1, 0));
        System.out.println("CHECK clamp " + Calc.clamp(150.5) + " " + Calc.clamp(-999) + " " + Calc.clamp(0.0 / 0.0));
        System.out.println("CHECK sw " + Calc.sw(1) + Calc.sw(5) + Calc.sw(9) + Calc.sw(7));
        System.out.println("CHECK lk " + Calc.lk("a") + Calc.lk("bb") + Calc.lk("zz"));
        System.out.println("CHECK fib " + Calc.fib(15));
        System.out.println("CHECK fops " + Calc.fops(3.5f, 2.0f));
        Circle c = new Circle(2.0);
        c.bump(); c.blockBump(); c.blockBump();
        System.out.println("CHECK circle " + c.describe() + " " + c.area() + " " + Circle.created);
        Shape s = c;
        System.out.println("CHECK iface " + s.name() + " " + (s.area() > 12));
        int[] a = ArraysOp.iota(5);
        System.out.println("CHECK iota " + a[0] + a[1] + a[2] + a[3] + a[4] + " sum " + ArraysOp.sum(new byte[]{1, 2, 3, -1}));
        int[][] g = ArraysOp.grid(3, 4);
        System.out.println("CHECK grid " + g[2][3]);
        System.out.println("CHECK flags " + ArraysOp.flags(3)[0] + " total " + ArraysOp.total(new long[]{1L << 40, -5}));
        System.out.println("CHECK upper " + new String(ArraysOp.upper("hello".toCharArray())));
        Object[] objs = new String[]{"x", "y"};
        System.out.println("CHECK pick " + ArraysOp.pick(objs, 1));
        try { Object o = null; o.toString(); } catch (NullPointerException e) { System.out.println("CHECK npe caught"); }
        try { ArraysOp.pick(new Object[0], 5); } catch (ArrayIndexOutOfBoundsException e) { System.out.println("CHECK aioobe caught"); }
        try { throw new IllegalStateException("boom"); } catch (IllegalStateException e) { System.out.println("CHECK throw " + e.getMessage()); }
        Object o = "str";
        System.out.println("CHECK inst " + (o instanceof String) + " " + (o instanceof Integer));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 3; i++) sb.append((char) ('a' + i));
        System.out.println("CHECK sb " + sb.toString().toUpperCase());
        synchronized (Main.class) { System.out.println("CHECK lock ok"); }
        System.out.println("CHECK fin " + wide(1));
        System.out.println("CHECK sync " + Calc.syncSum(10));
        System.out.println("CHECK bool " + Calc.boolPick(true) + Calc.boolPick(false));
        System.out.println("CHECK tern " + Calc.ternary("alice", true) + "|" + Calc.ternary("alice", false) + "|" + Calc.ternary("alice", false));
        System.out.println("CHECK rep " + Calc.repeatUse("x") + "|" + Calc.repeatUse("y"));
        System.out.println("CHECK flip " + Calc.slotFlip(7) + "|" + Calc.slotFlip(0));
        System.out.println("CHECK garble " + Calc.garble(Calc.garble("facet-vm", 7), 7));
        long vmAcc = Calc.benchMix(200000, 42), plainAcc = Calc.benchPlain(200000, 42);
        long t0 = System.nanoTime();
        for (int i = 0; i < 5; i++) Calc.benchMix(200000, 42);
        long t1 = System.nanoTime();
        for (int i = 0; i < 5; i++) Calc.benchPlain(200000, 42);
        long t2 = System.nanoTime();
        System.out.println("CHECK bench " + (vmAcc == plainAcc));
        System.err.println("PERF vm=" + (t1 - t0) / 5 / 200000 + "ns plain=" + (t2 - t1) / 5 / 200000 + "ns per-call");
    }
    static int wide(int x) { for (int i = 0; i < 300; i++) x += 200; return x; }
}
