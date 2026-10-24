package net.allenpixel.vmrt;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Immutable program metadata plus the lazy adapter cache for one caller Context, actual
 *  Pool, codeId and ABI. The owning Context keeps the instance, so the cache key can never
 *  collide across callers or class loaders and no global map is consulted.
 *
 *  The pool's site table is parsed and checked once, before the first dispatch. A malformed
 *  table fails closed: user code never executes against metadata this class has not
 *  verified. Adapter slots are published only as complete {@link AdapterEntry} values via
 *  compare-and-set; readers never lock. */
public final class ProgramState {
    private static final int HEADER = 1;
    private static final int ROW = 8;

    public final Context caller;
    public final Pool pool;
    public final int codeId;
    public final int abi;
    public final int wCount;
    public final int rCount;
    public final SiteSpec[] sites;
    private final AtomicReferenceArray<AdapterEntry> adapters;

    private ProgramState(Context caller, Pool pool, int codeId, int abi, int wCount, int rCount,
                         SiteSpec[] sites) {
        this.caller = caller;
        this.pool = pool;
        this.codeId = codeId;
        this.abi = abi;
        this.wCount = wCount;
        this.rCount = rCount;
        this.sites = sites;
        this.adapters = new AtomicReferenceArray<AdapterEntry>(sites.length);
    }

    static ProgramState create(Context caller, Pool pool, int codeId) {
        int abi, features;
        String generator;
        try {
            abi = pool.abi();
            features = pool.features();
            generator = pool.generator();
        } catch (AbstractMethodError legacy) {
            // A pool generated before the ABI existed still loads: interface methods are
            // linked lazily. Pairing it with this runtime must fail loudly, not run with
            // unknown frame and operand layouts.
            throw new IllegalStateException("facet-vm: legacy Pool paired with an ABI-aware runtime", legacy);
        }
        RuntimeAbi.check(abi, features, generator);
        // Same-name classes from another loader are not this build's Frame. The pool and the
        // interpreter runtime are injected together, so their defining loaders must agree.
        if (pool.getClass().getClassLoader() != Frame.class.getClassLoader())
            throw new IllegalStateException("facet-vm: Pool and Frame were defined by different class loaders");
        int wCount = pool.wCount(codeId);
        int rCount = pool.rCount(codeId);
        if (wCount < 0 || rCount < 0)
            throw new IllegalStateException("facet-vm: negative frame shape for code " + codeId);
        // The adapter-name table is optional and feature-gated: a pool that never routes a
        // site through Isa.TYPED_INVOKE neither declares the feature nor implements the
        // accessor, and pre-T5 pools must keep loading on this runtime.
        String[] adapterNames = null;
        if ((features & RuntimeAbi.FEATURE_TYPED_INVOKE) != 0) {
            try {
                adapterNames = pool.adapters(codeId);
            } catch (AbstractMethodError e) {
                throw new IllegalStateException(
                        "facet-vm: pool declares FEATURE_TYPED_INVOKE without an adapters table", e);
            }
        }
        return new ProgramState(caller, pool, codeId, abi, wCount, rCount,
                parse(pool, codeId, wCount, rCount, adapterNames));
    }

    private static SiteSpec[] parse(Pool pool, int codeId, int wCount, int rCount, String[] adapterNames) {
        int[] rows = pool.sites(codeId);
        if (rows == null || rows.length < HEADER)
            throw new IllegalStateException("facet-vm: missing site table for code " + codeId);
        int count = rows[0];
        if (count < 0)
            throw new IllegalStateException("facet-vm: negative site count for code " + codeId);
        long rowEnd = HEADER + (long) count * ROW;
        if (rowEnd > rows.length)
            throw new IllegalStateException("facet-vm: truncated site table for code " + codeId);
        int[] code = pool.code(codeId);
        Object[] consts = pool.consts(codeId);
        int opcodeKey = pool.opcodeKey();
        SiteSpec[] sites = new SiteSpec[count];
        if (adapterNames != null && adapterNames.length != count)
            throw new IllegalStateException("facet-vm: adapter table for code " + codeId
                    + " does not cover every site row");
        int previousSite = -1;
        int expectedInput = (int) rowEnd;
        for (int i = 0; i < count; i++) {
            int row = HEADER + i * ROW;
            int siteId = rows[row];
            int opVpc = rows[row + 1];
            int vmOpcode = rows[row + 2];
            int constIndex = rows[row + 3];
            int dstReg = rows[row + 4];
            int dstKind = rows[row + 5];
            int inputOffset = rows[row + 6];
            int inputCount = rows[row + 7];
            if (siteId < 0 || siteId <= previousSite)
                throw new IllegalStateException("facet-vm: site ids not strictly increasing at row " + i);
            if (opVpc < 0 || opVpc >= code.length || (code[opVpc] ^ opcodeKey) != vmOpcode)
                throw new IllegalStateException("facet-vm: site " + siteId + " opcode does not match the program");
            if (constIndex < 0 || constIndex >= consts.length)
                throw new IllegalStateException("facet-vm: site " + siteId + " constant out of range");
            checkDestination(siteId, dstReg, dstKind, wCount, rCount);
            if (inputOffset != expectedInput || inputCount < 0
                    || (long) inputOffset + inputCount > rows.length)
                throw new IllegalStateException("facet-vm: site " + siteId + " input range is not contiguous");
            int[] inputs = new int[inputCount];
            for (int k = 0; k < inputCount; k++) {
                int packed = rows[inputOffset + k];
                int register = packed >>> 1;
                int limit = (packed & 1) != 0 ? wCount : rCount;
                if (register < 0 || register >= limit)
                    throw new IllegalStateException("facet-vm: site " + siteId + " register out of range");
                inputs[k] = packed;
            }
            sites[i] = new SiteSpec(siteId, opVpc, vmOpcode, constIndex, dstReg, dstKind, inputs,
                    adapterNameFor(pool, codeId, adapterNames, i, siteId, vmOpcode));
            previousSite = siteId;
            expectedInput += inputCount;
        }
        if (expectedInput != rows.length)
            throw new IllegalStateException("facet-vm: site table has trailing metadata for code " + codeId);
        return sites;
    }

    /** Adapter names are encrypted with the method stream key (+4) and the site row index
     *  as salt, matching CodePoolGen's emission. A typed site needs a name; a legacy site
     *  must not carry one, so a tampered table fails closed before any user code runs. */
    private static String adapterNameFor(Pool pool, int codeId, String[] names,
                                         int index, int siteId, int vmOpcode) {
        boolean typed = vmOpcode == Isa.TYPED_INVOKE;
        if (typed && names == null)
            throw new IllegalStateException("facet-vm: site " + siteId + " of code " + codeId
                    + " uses the typed route without FEATURE_TYPED_INVOKE");
        if (names == null) return null;
        String cipher = names[index];
        String name = cipher == null ? "" : VM.decrypt(cipher, pool.key(codeId) + 4, index);
        if (typed) {
            for (int k = 0; k < name.length(); k++) {
                char c = name.charAt(k);
                if (!(c >= 'A' && c <= 'Z') && !(c >= 'a' && c <= 'z') && !(c >= '0' && c <= '9')
                        && c != '$' && c != '_')
                    throw new IllegalStateException("facet-vm: site " + siteId + " of code " + codeId
                            + " has a malformed adapter name");
            }
            if (name.isEmpty())
                throw new IllegalStateException("facet-vm: typed site " + siteId + " of code "
                        + codeId + " has no adapter name");
            return name;
        }
        if (!name.isEmpty())
            throw new IllegalStateException("facet-vm: legacy site " + siteId + " of code "
                    + codeId + " carries an adapter name");
        return null;
    }

    private static void checkDestination(int siteId, int dstReg, int dstKind, int wCount, int rCount) {
        if (dstKind == 0) {
            if (dstReg != -1)
                throw new IllegalStateException("facet-vm: void site " + siteId + " has a destination");
            return;
        }
        int limit;
        if (dstKind == 9) limit = rCount;
        else if (dstKind >= 1 && dstKind <= 8) limit = wCount;
        else throw new IllegalStateException("facet-vm: site " + siteId + " has an unknown result kind");
        if (dstReg < 0 || dstReg >= limit)
            throw new IllegalStateException("facet-vm: site " + siteId + " destination out of range");
    }

    /** Arena leases may hand a method a wider frame than it asked for; narrower is a bug. */
    void checkFrame(Frame frame) {
        if (frame.w.length < wCount || frame.r.length < rCount)
            throw new IllegalStateException("facet-vm: frame shape does not match code " + codeId
                    + " (need " + wCount + "/" + rCount + ")");
    }

    /** Site rows are strictly ordered by siteId (original bytecode PC), so the TYPED_INVOKE
     *  operand maps to its row with a binary search. A miss means the program stream and the
     *  site table disagree — that is corruption, not an adapter failure. */
    int siteIndexOf(int siteId) {
        int lo = 0, hi = sites.length - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            int id = sites[mid].siteId;
            if (id == siteId) return mid;
            if (id < siteId) lo = mid + 1; else hi = mid - 1;
        }
        throw new IllegalStateException("facet-vm: no site row for typed dispatch at pc " + siteId);
    }

    AdapterEntry adapter(int index) { return adapters.get(index); }

    /** First dispatch of a typed site: resolve the adapter against the original caller's
     *  Lookup as an exact (Frame)void static. No lock is held while resolving and only a
     *  complete handle is published, so a concurrent miss either wins the CAS or adopts the
     *  winner's equivalent entry. Linkage failures propagate like the JVM's own invoke-site
     *  errors and are not cached (P2 plan §8: v1 caches successful adapters only). */
    AdapterEntry resolveAdapter(int index, Context ctx) {
        SiteSpec spec = sites[index];
        if (spec.adapterName == null)
            throw new IllegalStateException("facet-vm: legacy site " + spec.siteId
                    + " cannot resolve an adapter");
        try {
            MethodHandle handle = ctx.lookup.findStatic(ctx.lookup.lookupClass(), spec.adapterName,
                    MethodType.methodType(void.class, Frame.class));
            AdapterEntry entry = new AdapterEntry(spec.siteId, abi, ctx.lookup.lookupClass(), handle, null);
            publish(index, entry);
            return adapter(index);
        } catch (NoSuchMethodException e) {
            NoSuchMethodError error = new NoSuchMethodError(ctx.lookup.lookupClass().getName()
                    + '.' + spec.adapterName + "(L" + Frame.class.getName().replace('.', '/') + ";)V");
            error.initCause(e);
            throw error;
        } catch (IllegalAccessException e) {
            IllegalAccessError error = new IllegalAccessError(e.getMessage());
            error.initCause(e);
            throw error;
        }
    }

    /** Publishes a fully built entry unless another caller won the slot first. */
    boolean publish(int index, AdapterEntry entry) {
        return entry != null && adapters.compareAndSet(index, null, entry);
    }
}
