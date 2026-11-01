package testapp;
public class Circle extends Base implements Shape {
    static int created = 0;
    double r;
    public Circle(double r) { super((int) r); this.r = r; created++; }
    public double area() { return 3.14159 * r * r; }
    public String name() { return "circle" + r; }
    public synchronized void bump() { counter++; }
    public void blockBump() { synchronized (this) { counter++; } }
}
