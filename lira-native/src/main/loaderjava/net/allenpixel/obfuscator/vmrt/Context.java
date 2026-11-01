package net.allenpixel.obfuscator.vmrt;

import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Resolution state owned by the original caller ClassValue, never a global loader map. */
public final class Context {
    final MethodHandles.Lookup lookup;
    final Map<String, Class<?>> classes = new HashMap<String, Class<?>>();
    // Pool indexes are immutable after volatile publication. Per-Pool rows permit
    // concurrent reads/publication without copying every codeId on a cold miss.
    // An identity index is essential: user Pool.equals/hashCode are not authority.
    private volatile Map<Pool, ConcurrentMap<Integer, Object[]>> constants =
            new IdentityHashMap<Pool, ConcurrentMap<Integer, Object[]>>();
    private volatile Map<Pool, ConcurrentMap<Integer, ProgramState>> programs =
            new IdentityHashMap<Pool, ConcurrentMap<Integer, ProgramState>>();
    // One already-published row, owned by this caller just like the full index.
    // A hit needs neither identity-map probing nor codeId boxing. Contention can
    // only replace this hint; canonical ownership/publication stays in programs.
    private volatile ProgramState recentProgram;

    Context(MethodHandles.Lookup lookup) { this.lookup = lookup; }

    /** Warm reads never acquire the Context monitor. Pool accessors can load
     *  classes or reenter the VM: candidate construction/verification stays outside
     *  both the Context monitor and ConcurrentMap publication. Only the first
     *  successful use of a Pool copies its identity index under this monitor.
     *  Ownership remains caller ClassValue -> Context -> actual Pool -> codeId. */
    ProgramState program(Pool pool, int codeId) {
        ProgramState state = recentProgram;
        if (state != null && state.pool == pool && state.codeId == codeId) return state;
        ConcurrentMap<Integer, ProgramState> rows = programs.get(pool);
        state = rows == null ? null : rows.get(codeId);
        if (state != null) {
            recentProgram = state;
            return state;
        }
        ProgramState candidate = ProgramState.create(this, pool, codeId);
        if (rows == null) {
            synchronized (this) {
                rows = programs.get(pool);
                if (rows == null) {
                    rows = new ConcurrentHashMap<Integer, ProgramState>();
                    Map<Pool, ConcurrentMap<Integer, ProgramState>> next =
                            new IdentityHashMap<Pool, ConcurrentMap<Integer, ProgramState>>(programs);
                    next.put(pool, rows);
                    programs = next;
                }
            }
        }
        state = rows.putIfAbsent(codeId, candidate);
        if (state == null) state = candidate;
        recentProgram = state;
        return state;
    }

    Object[] constants(Pool pool, int codeId) {
        ConcurrentMap<Integer, Object[]> rows = constants.get(pool);
        Object[] row = rows == null ? null : rows.get(codeId);
        if (row != null) return row;
        Object[] candidate = pool.consts(codeId).clone();
        // The pool remains an immutable template; each caller owns its resolved copies.
        for (int i = 0; i < candidate.length; i++) {
            if (candidate[i] instanceof Object[]) candidate[i] = ((Object[]) candidate[i]).clone();
            else if (candidate[i] instanceof char[]) candidate[i] = ((char[]) candidate[i]).clone();
            else if (candidate[i] instanceof int[]) candidate[i] = ((int[]) candidate[i]).clone();
        }
        if (rows == null) {
            synchronized (this) {
                rows = constants.get(pool);
                if (rows == null) {
                    rows = new ConcurrentHashMap<Integer, Object[]>();
                    Map<Pool, ConcurrentMap<Integer, Object[]>> next =
                            new IdentityHashMap<Pool, ConcurrentMap<Integer, Object[]>>(constants);
                    next.put(pool, rows);
                    constants = next;
                }
            }
        }
        row = rows.putIfAbsent(codeId, candidate);
        return row == null ? candidate : row;
    }
}
