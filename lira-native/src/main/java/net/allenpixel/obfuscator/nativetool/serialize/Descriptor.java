package net.allenpixel.obfuscator.nativetool.serialize;

/** Descriptor utilities. Kind codes match the exact JNI call/field families needed by the C runtime:
 *  0=V(void) 1=Z 2=B 3=C 4=S 5=I 6=J 7=F 8=D 9=object/ref. */
public final class Descriptor {
    public static int kindOf(char c) {
        switch (c) {
            case 'Z': return 1;
            case 'B': return 2;
            case 'C': return 3;
            case 'S': return 4;
            case 'I': return 5;
            case 'J': return 6;
            case 'F': return 7;
            case 'D': return 8;
            case 'V': return 0;
            default: return 9; // 'L' or '['
        }
    }

    /** kind 0: field descriptor; kind 1: method descriptor (return type). */
    public static int sortOf(String desc, int kind) {
        String t = kind == 1 ? desc.substring(desc.indexOf(')') + 1) : desc;
        return kindOf(t.charAt(0));
    }

    /** Local-variable slot width of a parameter kind (long/double take 2). */
    public static int widthOf(int kind) { return (kind == 6 || kind == 8) ? 2 : 1; }

    /** Parameter kinds of a method descriptor, in order. */
    public static int[] paramKinds(String desc) {
        java.util.List<Integer> out = new java.util.ArrayList<>();
        int i = 1;
        while (desc.charAt(i) != ')') {
            char c = desc.charAt(i);
            switch (c) {
                case 'Z': case 'B': case 'C': case 'S': case 'I': case 'J': case 'F': case 'D':
                    out.add(kindOf(c)); i++; break;
                default: // 'L' or '[' -> object
                    while (desc.charAt(i) == '[') i++;
                    if (desc.charAt(i) == 'L') i = desc.indexOf(';', i) + 1; else i++;
                    out.add(9);
            }
        }
        int[] r = new int[out.size()];
        for (int k = 0; k < r.length; k++) r[k] = out.get(k);
        return r;
    }

    /** JNI C parameter type for a descriptor char. */
    public static String cParamType(int kind) {
        switch (kind) {
            case 1: return "jboolean";
            case 2: return "jbyte";
            case 3: return "jchar";
            case 4: return "jshort";
            case 5: return "jint";
            case 6: return "jlong";
            case 7: return "jfloat";
            case 8: return "jdouble";
            default: return "jobject";
        }
    }
}
