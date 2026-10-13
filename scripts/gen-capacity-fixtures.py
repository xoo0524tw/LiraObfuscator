"""One-off generator for the two capacity-boundary fixtures.

The signatures are long enough that hand-typing them would be a source of silent errors,
and the exact parameter / dimension counts ARE the thing under test. The generated .java
files are checked in; this script only exists so the counts are reproducible.
"""
import pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent / "differential" / "fixtures"


def params(n, start=0):
    return ", ".join("int p%02d" % (start + i) for i in range(n))


def args(values):
    return ", ".join(values)


def wide_params():
    d = ROOT / "wide-params" / "src" / "diff"
    d.mkdir(parents=True, exist_ok=True)
    body = []
    body.append("package diff;\n")
    body.append("")
    body.append("/** jnic_interp.c declares \"jvalue args[40]\" and fnj_pop_args declares \"jint kinds[40]\".")
    body.append(" *  Neither is bounds-checked, and the number of parameters of a CALLEE is invisible to the")
    body.append(" *  maxStack/maxLocals selection gate, so one call with 41 arguments writes past both arrays.")
    body.append(" *  sink40 is the control: it must match plain exactly. */")
    body.append("public class WideParams {")
    body.append("    static int sink40(%s) {" % params(40))
    body.append("        return p00 + p39;")
    body.append("    }")
    body.append("")
    body.append("    static int sink41(%s) {" % params(41))
    body.append("        return p00 + p40;")
    body.append("    }")
    body.append("")
    body.append("    static int call40(int x) {")
    body.append("        return sink40(%s);" % args(["x"] + ["1"] * 38 + ["x + 1"]))
    body.append("    }")
    body.append("")
    body.append("    static int call41(int x) {")
    body.append("        return sink41(%s);" % args(["x"] + ["1"] * 39 + ["x + 1"]))
    body.append("    }")
    body.append("")
    body.append("    public static void main(String[] argv) {")
    body.append("        System.out.println(\"at40=\" + call40(20));")
    body.append("        System.out.println(\"at41=\" + call41(20));")
    body.append("    }")
    body.append("}")
    (d / "WideParams.java").write_text("\n".join(body) + "\n", encoding="utf-8", newline="\n")


def deep_array():
    d = ROOT / "deep-array" / "src" / "diff"
    d.mkdir(parents=True, exist_ok=True)
    body = []
    body.append("package diff;\n")
    body.append("")
    body.append("/** multianewarray in jnic_interp.c fills \"jint dims[16]\" from the code stream's dimension")
    body.append(" *  byte, with no bound check, then hands it to java.lang.reflect.Array.newInstance. A legal")
    body.append(" *  17-dimensional array initialiser therefore writes one jint past the array. dims16 is the")
    body.append(" *  control and must match plain exactly. */")
    body.append("public class DeepArray {")
    for n in (2, 16, 17):
        body.append("    static Object dims%d() {" % n)
        body.append("        return new int%s;" % "".join("[1]" for _ in range(n)))
        body.append("    }")
        body.append("")
    body.append("    static String describe(Object o) {")
    body.append("        int dims = 0;")
    body.append("        Class<?> k = o.getClass();")
    body.append("        while (k.isArray()) { dims++; k = k.getComponentType(); }")
    body.append("        return dims + \"/\" + k.getName();")
    body.append("    }")
    body.append("")
    body.append("    public static void main(String[] argv) {")
    body.append("        System.out.println(\"d2=\" + describe(dims2()));")
    body.append("        System.out.println(\"d16=\" + describe(dims16()));")
    body.append("        System.out.println(\"d17=\" + describe(dims17()));")
    body.append("    }")
    body.append("}")
    (d / "DeepArray.java").write_text("\n".join(body) + "\n", encoding="utf-8", newline="\n")


if __name__ == "__main__":
    wide_params()
    deep_array()
    print("generated wide-params and deep-array")
