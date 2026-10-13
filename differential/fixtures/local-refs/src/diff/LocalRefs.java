package diff;

import java.util.ArrayList;
import java.util.List;

/** jnic_interp.c wraps the whole interpreted body in PushLocalFrame(1024) and pops it only
 *  at return. Every CallObjectMethodA / GetObjectField / GetObjectArrayElement inside a loop
 *  adds a local reference that is never deleted, so a long loop accumulates references for
 *  the entire method execution. Run with -Xcheck:jni so HotSpot reports the overflow. */
public class LocalRefs {
    static int totalLength(List<String> list, int iterations) {
        int n = 0;
        for (int i = 0; i < iterations; i++) {
            String s = list.get(i & 63);
            n += s.length();
        }
        return n;
    }

    public static void main(String[] argv) {
        List<String> l = new ArrayList<String>();
        for (int i = 0; i < 64; i++) l.add("item-" + i);
        System.out.println("total=" + totalLength(l, 20000));
        System.out.println("again=" + totalLength(l, 2000));
    }
}
