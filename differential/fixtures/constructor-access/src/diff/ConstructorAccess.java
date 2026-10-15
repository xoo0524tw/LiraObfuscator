package diff;
import diff.link.*;
public class ConstructorAccess {
    public static int effects;
    static int side() { return ++effects; }
    public static Object missing() { return new CtorTargets.Missing(side()); }
    public static Object privateCtor() { return new CtorTargets.Private(side()); }
    public static Object hidden() { return new HiddenTarget(side()); }
    public static Class<?> literal() { return HiddenTarget.class; }
    public static boolean instance(Object value) { return value instanceof HiddenTarget; }
    public static void main(String[] args) {
        for(int i=0;i<6;i++) {
            effects=0;String result;
            try {
                switch(i){case 0:missing();result="returned";break;case 1:privateCtor();result="returned";break;
                    case 2:hidden();result="returned";break;case 3:literal();result="returned";break;
                    default:result=String.valueOf(instance(i==4?null:new Object()));break;}
            }catch(Throwable e){result=e.getClass().getName();}
            System.out.println(i+":"+result+":"+effects);
        }
    }
}
