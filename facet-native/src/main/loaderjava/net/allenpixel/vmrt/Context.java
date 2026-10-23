package net.allenpixel.vmrt;

import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/** Resolution state owned by the original caller ClassValue, never a global loader map. */
public final class Context {
    final MethodHandles.Lookup lookup;
    final Map<String, Class<?>> classes = new HashMap<String, Class<?>>();
    private final Map<Pool, Map<Integer, Object[]>> constants = new IdentityHashMap<Pool, Map<Integer, Object[]>>();
    private final Map<Pool, Map<Integer, ProgramState>> programs = new IdentityHashMap<Pool, Map<Integer, ProgramState>>();

    Context(MethodHandles.Lookup lookup) { this.lookup = lookup; }

    /** The cache key is this caller Context (the owner), the actual Pool instance, the
     *  codeId and the ABI checked while creating the state. Creation is synchronized; the
     *  returned state is immutable and every execution-path read is lock-free. */
    synchronized ProgramState program(Pool pool, int codeId) {
        Map<Integer, ProgramState> rows = programs.get(pool);
        if (rows == null) { rows = new HashMap<Integer, ProgramState>(); programs.put(pool, rows); }
        ProgramState state = rows.get(codeId);
        if (state == null) { state = ProgramState.create(this, pool, codeId); rows.put(codeId, state); }
        return state;
    }

    synchronized Object[] constants(Pool pool, int codeId) {
        Map<Integer, Object[]> rows = constants.get(pool);
        if (rows == null) { rows = new HashMap<Integer, Object[]>(); constants.put(pool, rows); }
        Object[] row = rows.get(codeId);
        if (row == null) {
            row = pool.consts(codeId).clone();
            // The pool remains an immutable template. Method/field specs and class/string
            // constants are resolved only in this caller's copy, including nested calls.
            for (int i = 0; i < row.length; i++) {
                if (row[i] instanceof Object[]) row[i] = ((Object[]) row[i]).clone();
                else if (row[i] instanceof char[]) row[i] = ((char[]) row[i]).clone();
            }
            rows.put(codeId, row);
        }
        return row;
    }
}
