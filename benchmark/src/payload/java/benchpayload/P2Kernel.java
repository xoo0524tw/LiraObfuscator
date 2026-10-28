package benchpayload;

/** Selected bodies remain in the VM; Cell and Java callback targets remain ordinary Java. */
public final class P2Kernel {
    private P2Kernel() { }
    public static final class Cell {
        public long word;
        public volatile long published;
        public Object reference;
    }
    public interface Operation { long apply(long value); }
    public static final class Add implements Operation {
        public long apply(long value) { return value + 7; }
    }
    public static final class Xor implements Operation {
        public long apply(long value) { return value ^ 31; }
    }
    public static final class ColdTarget {
        public static long value = 37;
        public static long apply(long value) { return value * 3; }
    }
    public static long stub(long value) { return value; }
    public static long invokeOnly(Operation operation, long value, int sites) {
        // Four distinct bytecode callsites, not four repeated benchmark invocations.
        value = operation.apply(value);
        if (sites > 1) value = operation.apply(value);
        if (sites > 2) value = operation.apply(value);
        if (sites > 3) value = operation.apply(value);
        return value;
    }
    public static long fieldOnly(Cell cell, long value) {
        cell.word = value;
        cell.published = cell.word + 3;
        cell.reference = cell;
        return cell.published + (cell.reference == cell ? 1 : 0);
    }
    public static long invokeField(Cell cell, Operation operation, long value) {
        cell.word = operation.apply(value);
        cell.published = cell.word;
        return operation.apply(cell.published);
    }
    public static long recursion(long value, int depth) {
        if (depth == 0) return value;
        return value + recursion(value + 3, depth - 1);
    }
    public static long callback(long value, int depth) {
        if (depth == 0) return value;
        return value + javaCallback(value + 3, depth - 1);
    }
    // Not selected: the transition is VM -> Java -> VM, at every recursive level.
    public static long javaCallback(long value, int depth) { return callback(value, depth); }
    public static long exceptionFinally(Cell cell, int value, int divisor) {
        long result;
        try { result = value / divisor; }
        catch (ArithmeticException error) { result = value ^ 0x5A5A5A5A; }
        finally { cell.word = value + 17L; }
        return result + cell.word;
    }
    public static long shape(long value, Cell[] cells) {
        // Vary live references across a nested entry; allocation belongs to setup.
        Cell a = cells[0], b = cells[1], c = cells[2], d = cells[3];
        long nested = stub(value);
        return nested + a.word + b.word + c.word + d.word + cells.length;
    }
    public static long cold(long value) { return ColdTarget.apply(value) + ColdTarget.value; }
}
