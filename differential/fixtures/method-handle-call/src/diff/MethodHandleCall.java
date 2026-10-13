package diff;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * MethodHandle.invoke and invokeExact are signature-polymorphic: the compiler emits an
 * invocation whose descriptor is the call site's shape, and the JVM links them specially.
 * Resolving them through JNI GetMethodID and calling them with CallObjectMethod is a
 * reflective invocation, which the JVM refuses with
 * "UnsupportedOperationException: MethodHandle.invoke cannot be invoked reflectively".
 *
 * docs/vmplan.md records this for --vm-nativeize-runtime, where the converted VM.run makes
 * every call through a MethodHandle. This fixture checks the narrower question: does plain
 * --select break a user method that calls invokeExact itself? Serializer.scan accepts the
 * invocation, so nothing currently rejects it at conversion time.
 *
 * addExact is the control: an ordinary static call, no signature-polymorphic method.
 */
public class MethodHandleCall {
    static final MethodHandle TARGET;
    static {
        try {
            TARGET = MethodHandles.lookup().findStatic(MethodHandleCall.class, "add",
                    MethodType.methodType(int.class, int.class, int.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    static int add(int a, int b) { return a + b; }

    static int addOrdinary(int a, int b) { return add(a, b); }

    static int addExact(int a, int b) throws Throwable {
        return (int) TARGET.invokeExact(a, b);
    }

    static int addInvoke(int a, int b) throws Throwable {
        return (int) TARGET.invoke(a, b);
    }

    public static void main(String[] args) throws Throwable {
        System.out.println("ordinary=" + addOrdinary(2, 3));
        System.out.println("exact=" + addExact(2, 3));
        System.out.println("invoke=" + addInvoke(2, 3));
    }
}
