package probe; public class Main {
 public static long call(){dep.Base b=dep.Factory.make();return b.answer()+1234567890123L;}
 public static double field(){dep.Base b=dep.Factory.make();return b.value+12345.6789;}
 public static void main(String[] a){try{System.out.println("call="+call());}catch(Throwable t){System.out.println("call="+t.getClass().getName());}try{System.out.println("field="+field());}catch(Throwable t){System.out.println("field="+t.getClass().getName());}}
}