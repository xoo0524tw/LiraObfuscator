package diff;
import diff.base.Base;
public class ProtectedAccess extends Base {
    public int read(ProtectedAccess child,Base ordinary) {
        return super.protectedValue+child.protectedValue+ordinary.publicValue+super.inherited()+ordinary.ordinary();
    }
    public void write(ProtectedAccess child,int value) { super.protectedValue=value;child.protectedValue=value+1; }
    public static int knownNull() { ProtectedAccess value=null;return value.protectedValue; }
    public static void main(String[] args) {
        ProtectedAccess a=new ProtectedAccess(), b=new ProtectedAccess();Base c=new Base();
        System.out.println(a.read(b,c));a.write(b,20);System.out.println(a.read(b,c));
        try{a.read(null,c);}catch(NullPointerException expected){System.out.println("null-child");}
        try{knownNull();}catch(NullPointerException expected){System.out.println("known-null");}
    }
}
