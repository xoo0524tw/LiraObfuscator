package net.allenpixel.obfuscator.nativetool.classfile;

import java.lang.invoke.VarHandle;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Signature-polymorphic methods (JVMS 2.9.3). javac emits a call site whose descriptor is the
 * shape of that particular invocation, and only the JVM's special linking rule can resolve it:
 * MethodHandle declares an Object return; VarHandle access modes may return primitives or void.
 *
 * Both backends resolve calls by (name, descriptor) instead. The native interpreter asks JNI for
 * GetMethodID with the call-site descriptor, which fails with NoSuchMethodError; when the
 * descriptor happens to be the declared one, GetMethodID succeeds and the reflective call then
 * throws UnsupportedOperationException("MethodHandle.invoke cannot be invoked reflectively").
 * The VM backend walks getDeclaredMethods() and compares descriptor strings, which never matches
 * a call-site shape, so it throws NoSuchMethodError too. Neither failure is reachable from the
 * tool, which used to exit 0 and hand back a jar that throws on first execution.
 *
 * Supporting these would mean emulating the JVM's signature-polymorphic linkage in C and in the
 * Java VM runtime. That is a backend feature, not a fix, so the tool refuses the method instead
 * and leaves it as ordinary bytecode.
 */
public final class SignaturePolymorphic {

    public static final String METHOD_HANDLE = "java/lang/invoke/MethodHandle";
    public static final String VAR_HANDLE = "java/lang/invoke/VarHandle";

    /** MethodHandle declares exactly two signature-polymorphic methods. invokeWithArguments is
     *  not one of them: it is an ordinary method and works through both backends. */
    private static final Set<String> METHOD_HANDLE_NAMES = setOf("invoke", "invokeExact");

    /** VarHandle's signature-polymorphic methods are exactly its access modes, so the set is read
     *  from the enum rather than transcribed. It is stable across JDK releases but deriving it
     *  keeps the gate correct if an access mode is ever added. */
    private static final Set<String> VAR_HANDLE_NAMES = accessModes();

    private SignaturePolymorphic() { }

    private static Set<String> setOf(String... names) {
        Set<String> s = new LinkedHashSet<>();
        Collections.addAll(s, names);
        return Collections.unmodifiableSet(s);
    }

    private static Set<String> accessModes() {
        Set<String> s = new LinkedHashSet<>();
        for (VarHandle.AccessMode mode : VarHandle.AccessMode.values()) s.add(mode.methodName());
        return Collections.unmodifiableSet(s);
    }

    /** owner is the internal form, as it appears in the constant pool. */
    public static boolean isCall(String owner, String name) {
        if (METHOD_HANDLE.equals(owner)) return METHOD_HANDLE_NAMES.contains(name);
        if (VAR_HANDLE.equals(owner)) return VAR_HANDLE_NAMES.contains(name);
        return false;
    }

    public static String reason(String owner, String name) {
        return "calls the signature-polymorphic method " + owner.replace('/', '.') + '.' + name
                + ", which neither backend can link; leave the method as bytecode";
    }
}
