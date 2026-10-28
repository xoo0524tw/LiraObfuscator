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

    /** Only lookup/publication holds this monitor. Pool accessors can load classes or
     *  reenter the VM; duplicate candidates are built and verified entirely outside it.
     *  Ownership remains caller ClassValue -> Context -> actual Pool -> codeId. */
    ProgramState program(Pool pool, int codeId) {
        synchronized (this) {
            Map<Integer, ProgramState> rows = programs.get(pool);
            ProgramState state = rows == null ? null : rows.get(codeId);
            if (state != null) return state;
        }
        ProgramState candidate = ProgramState.create(this, pool, codeId);
        synchronized (this) {
            Map<Integer, ProgramState> rows = programs.get(pool);
            if (rows == null) { rows = new HashMap<Integer, ProgramState>(); programs.put(pool, rows); }
            ProgramState state = rows.get(codeId);
            if (state != null) return state;
            rows.put(codeId, candidate);
            return candidate;
        }
    }

    Object[] constants(Pool pool, int codeId) {
        synchronized (this) {
            Map<Integer, Object[]> rows = constants.get(pool);
            Object[] row = rows == null ? null : rows.get(codeId);
            if (row != null) return row;
        }
        Object[] candidate = pool.consts(codeId).clone();
        // The pool remains an immutable template; each caller owns its resolved copies.
        for (int i = 0; i < candidate.length; i++) {
            if (candidate[i] instanceof Object[]) candidate[i] = ((Object[]) candidate[i]).clone();
            else if (candidate[i] instanceof char[]) candidate[i] = ((char[]) candidate[i]).clone();
            else if (candidate[i] instanceof int[]) candidate[i] = ((int[]) candidate[i]).clone();
        }
        synchronized (this) {
            Map<Integer, Object[]> rows = constants.get(pool);
            if (rows == null) { rows = new HashMap<Integer, Object[]>(); constants.put(pool, rows); }
            Object[] row = rows.get(codeId);
            if (row != null) return row;
            rows.put(codeId, candidate);
            return candidate;
        }
    }
}
