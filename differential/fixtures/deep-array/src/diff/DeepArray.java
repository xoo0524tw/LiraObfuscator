package diff;


/** multianewarray in jnic_interp.c fills "jint dims[16]" from the code stream's dimension
 *  byte, with no bound check, then hands it to java.lang.reflect.Array.newInstance. A legal
 *  17-dimensional array initialiser therefore writes one jint past the array. dims16 is the
 *  control and must match plain exactly. */
public class DeepArray {
    static Object dims2() {
        return new int[1][1];
    }

    static Object dims16() {
        return new int[1][1][1][1][1][1][1][1][1][1][1][1][1][1][1][1];
    }

    static Object dims17() {
        return new int[1][1][1][1][1][1][1][1][1][1][1][1][1][1][1][1][1];
    }

    static String describe(Object o) {
        int dims = 0;
        Class<?> k = o.getClass();
        while (k.isArray()) { dims++; k = k.getComponentType(); }
        return dims + "/" + k.getName();
    }

    public static void main(String[] argv) {
        System.out.println("d2=" + describe(dims2()));
        System.out.println("d16=" + describe(dims16()));
        System.out.println("d17=" + describe(dims17()));
    }
}
