package diff;


/** jnic_interp.c declares "jvalue args[40]" and fnj_pop_args declares "jint kinds[40]".
 *  Neither is bounds-checked, and the number of parameters of a CALLEE is invisible to the
 *  maxStack/maxLocals selection gate, so one call with 41 arguments writes past both arrays.
 *  sink40 is the control: it must match plain exactly. */
public class WideParams {
    static int sink40(int p00, int p01, int p02, int p03, int p04, int p05, int p06, int p07, int p08, int p09, int p10, int p11, int p12, int p13, int p14, int p15, int p16, int p17, int p18, int p19, int p20, int p21, int p22, int p23, int p24, int p25, int p26, int p27, int p28, int p29, int p30, int p31, int p32, int p33, int p34, int p35, int p36, int p37, int p38, int p39) {
        return p00 + p39;
    }

    static int sink41(int p00, int p01, int p02, int p03, int p04, int p05, int p06, int p07, int p08, int p09, int p10, int p11, int p12, int p13, int p14, int p15, int p16, int p17, int p18, int p19, int p20, int p21, int p22, int p23, int p24, int p25, int p26, int p27, int p28, int p29, int p30, int p31, int p32, int p33, int p34, int p35, int p36, int p37, int p38, int p39, int p40) {
        return p00 + p40;
    }

    static int call40(int x) {
        return sink40(x, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, x + 1);
    }

    static int call41(int x) {
        return sink41(x, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, x + 1);
    }

    public static void main(String[] argv) {
        System.out.println("at40=" + call40(20));
        System.out.println("at41=" + call41(20));
    }
}
