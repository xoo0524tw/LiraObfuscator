package diff;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

public final class VmValueSemantics {
    @Retention(RetentionPolicy.CLASS)
    @Target(ElementType.METHOD)
    public @interface Protect {}

    public static final class Box {
        public final long value;
        public Box(long value, double fraction) { this.value = value + (long) fraction; }
    }

    @Protect
    static long construct(long value, double fraction) {
        return new Box(value + new Box(3L, 2.0).value, fraction).value;
    }

    @Protect
    static long conditional(boolean choose) {
        return ((Box) asObject(new Box(choose ? 4L : 9L, 0.0))).value;
    }

    private static Object asObject(Object value) { return value; }

    @Protect
    static long alias() { return 42L; } // Replaced by the generator.

    static boolean booleanStore(int value) { return (value & 1) != 0; } // Replaced by the generator.

    static float floatStore(float[] array, float value) {
        array[0] = value;
        return array[0];
    }

    static double doubleStore(double[] array, double value) {
        array[0] = value;
        return array[0];
    }

    public static void main(String[] args) {
        System.out.println("construct=" + construct(20L, 2.5));
        System.out.println("aliases=" + conditional(true) + "," + conditional(false) + "," + alias());
        System.out.println("boolean-store=" + booleanStore(0) + "," + booleanStore(1) + ","
                + booleanStore(2) + "," + booleanStore(-1));
        float[] floats = new float[1];
        double[] doubles = new double[1];
        System.out.println("float-store=" + floatStore(floats, -0.0f) + "," + floats[0]);
        System.out.println("double-store=" + doubleStore(doubles, 3.25) + "," + doubles[0]);
    }
}
