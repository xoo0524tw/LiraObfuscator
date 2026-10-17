package diff;

/** The throwable and everything it references must survive frame release, and a
 *  handler nested inside a converted method must observe the same instance the
 *  callee threw. Releasing the frame before the result or the throwable has been
 *  moved to a JVM local would drop these roots. */
public class ArenaExceptionRoots {
    static class Payload {
        final String tag;
        Payload(String tag) { this.tag = tag; }
    }

    static int throwWith(String tag, Object keepAlive, long wide) {
        if (keepAlive == null) throw new NullPointerException("null-payload");
        throw new IllegalStateException(tag + ":" + ((Payload) keepAlive).tag + ":" + wide);
    }

    static int rethrowNested(int depth) {
        try {
            if (depth == 0) throw new IllegalStateException("bottom");
            return rethrowNested(depth - 1);
        } catch (IllegalStateException e) {
            throw new IllegalStateException("wrapped@" + depth, e);
        }
    }

    static int caughtInside(int n) {
        int total = 0;
        for (int i = 0; i < n; i++) {
            try {
                total += throwWith("inner", new Payload("p" + i), i);
            } catch (IllegalStateException e) {
                total += e.getMessage().length();
            }
        }
        return total;
    }

    static Object returnWhileThrowing(Object value, boolean fail) {
        Object[] held = new Object[4];
        for (int i = 0; i < held.length; i++) held[i] = value;
        if (fail) throw new IllegalStateException("after-fill");
        return held[held.length - 1];
    }

    public static void main(String[] args) {
        Payload p = new Payload("kept");
        try {
            throwWith("outer", p, 42L);
            System.out.println("outer=none");
        } catch (IllegalStateException e) {
            System.out.println("outer=" + e.getMessage());
        }
        try {
            rethrowNested(17);
            System.out.println("chain=none");
        } catch (IllegalStateException e) {
            int depth = 0;
            for (Throwable t = e; t != null; t = t.getCause()) depth++;
            System.out.println("chain=" + depth + ":" + e.getMessage());
        }
        System.out.println("caught=" + caughtInside(5));
        Object token = new Object();
        System.out.println("normal=" + (returnWhileThrowing(token, false) == token));
        try {
            returnWhileThrowing(token, true);
            System.out.println("throwing=none");
        } catch (IllegalStateException e) {
            System.out.println("throwing=" + e.getMessage());
        }
        try {
            throwWith("null", null, 0L);
        } catch (NullPointerException e) {
            System.out.println("npe=" + e.getMessage());
        }
        System.out.println("ok");
    }
}
