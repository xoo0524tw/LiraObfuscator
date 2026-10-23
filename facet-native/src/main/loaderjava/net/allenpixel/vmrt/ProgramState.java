package net.allenpixel.vmrt;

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
        return new ProgramState(caller, pool, codeId, abi, wCount, rCount,
                parse(pool, codeId, wCount, rCount));
    }

    private static SiteSpec[] parse(Pool pool, int codeId, int wCount, int rCount) {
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
            sites[i] = new SiteSpec(siteId, opVpc, vmOpcode, constIndex, dstReg, dstKind, inputs);
            previousSite = siteId;
            expectedInput += inputCount;
        }
        if (expectedInput != rows.length)
            throw new IllegalStateException("facet-vm: site table has trailing metadata for code " + codeId);
        return sites;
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

    AdapterEntry adapter(int index) { return adapters.get(index); }

    /** Publishes a fully built entry unless another caller won the slot first. */
    boolean publish(int index, AdapterEntry entry) {
        return entry != null && adapters.compareAndSet(index, null, entry);
    }
}
