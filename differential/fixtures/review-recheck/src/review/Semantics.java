package review;
public class Semantics {
  static final StringBuilder TRACE = new StringBuilder();
  public interface I { int VALUE = init(); static int init() { return 42; } }
  public static class C implements I {}
  public interface A { default int answer() { return 43; } }
  public interface B extends A {}
  public static class D implements B {}
  public static class Literal { static { TRACE.append("L"); } }
  public static class Construct { static { TRACE.append("C"); } int v; Construct(int v) { this.v=v; } }
  static int arg() { TRACE.append("A"); return 7; }
  public static int interfaceField() { return C.VALUE; }
  public static int inheritedDefault() { return new D().answer(); }
  public static String classLiteral() { Class<?> c = Literal.class; return TRACE.toString(); }
  public static String newOrder() { Construct c = new Construct(arg()); return TRACE.toString(); }
  public static void main(String[] args) {
    try { System.out.println("field="+interfaceField()); } catch(Throwable t) {System.out.println("field="+t.getClass().getName());}
    try { System.out.println("default="+inheritedDefault()); } catch(Throwable t) {System.out.println("default="+t.getClass().getName());}
    TRACE.setLength(0); try { System.out.println("literal="+classLiteral()); } catch(Throwable t) {System.out.println("literal="+t.getClass().getName());}
    TRACE.setLength(0); try { System.out.println("new="+newOrder()); } catch(Throwable t) {System.out.println("new="+t.getClass().getName());}
  }
}