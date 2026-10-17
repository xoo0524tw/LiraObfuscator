package probe; public class Main {
 public static int field(){dep.Base b=dep.Factory.make();return b.value;}
 public static int call(){dep.Base b=dep.Factory.make();return b.answer();}
 public static int write(){dep.Base b=dep.Factory.make();b.value=17;return b.value;}
 public static int nullRead(){dep.Base b=dep.Factory.nil();return b.value;}
 public static int nullWrite(){dep.Base b=dep.Factory.nil();b.value=fail();return 0;}
 public static int fail(){throw new ArithmeticException();}
 public static void main(String[] a){
  try{System.out.println("field="+field());}catch(Throwable t){System.out.println("field="+t.getClass().getName());}
  try{System.out.println("call="+call());}catch(Throwable t){System.out.println("call="+t.getClass().getName());}
  System.out.println("write="+write());
  try{nullRead();throw new AssertionError();}catch(NullPointerException expected){System.out.println("null-read");}
  try{nullWrite();throw new AssertionError();}catch(ArithmeticException expected){System.out.println("argument-before-null");}
 }
}
