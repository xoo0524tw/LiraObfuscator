package diff;
public class ErrorObservation {
    public static String cast(Object input) { return (String)input; }
    public static String[] arrayCast(Object input) { return (String[])input; }
    public static String own(boolean nested) {
        try { if(nested)throw new IllegalStateException("stable-user-message");return "ok"; }
        catch(IllegalStateException e){return e.getClass().getName()+":"+e.getMessage();}
    }
    public static void main(String[] args) {
        for(int i=0;i<2;i++)try{if(i==0)cast(Integer.valueOf(1));else arrayCast(new int[1]);}
        catch(ClassCastException e){System.out.println(e.getClass().getName()+":"+e.getMessage());}
        System.out.println(cast(null));System.out.println(own(true));System.out.println(own(false));
    }
}
