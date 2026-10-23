package net.allenpixel.vmrt;

/** Focused T4 check: ProgramState parses and validates the pool site table, rejects mixed
 *  or corrupt contracts before execution, and publishes only complete adapter entries. */
public final class ProgramStateCheck {
    private static final int KEY = 0x5A5A5A5A;

    static final class FakePool implements Pool {
        int abi = RuntimeAbi.MAJOR;
        int features = RuntimeAbi.FEATURE_SITES;
        String generator = RuntimeAbi.GENERATOR;
        boolean legacyAbi;
        int wCount = 1, rCount = 2;
        int[] sites, code = {Isa.INVOKE_V ^ KEY};
        Object[] consts = {null, null};

        public int abi() {
            if (legacyAbi) throw new AbstractMethodError();
            return abi;
        }
        public int features() { return features; }
        public String generator() { return generator; }
        public int wCount(int codeId) { return wCount; }
        public int rCount(int codeId) { return rCount; }
        public int[] sites(int codeId) { return sites; }
        public int[] code(int codeId) { return code; }
        public Object[] consts(int codeId) { return consts; }
        public int opcodeKey() { return KEY; }
        public int[] handlers(int codeId) { return new int[0]; }
        public int[] pcMap(int codeId) { return new int[]{0}; }
        public int excReg(int codeId) { return 0; }
        public int key(int codeId) { return 1; }
        public int checksum(int codeId) { return 0; }
    }

    private static int[] validSites() {
        // count, then row {siteId, opVpc, vmOpcode, constIndex, dstReg, dstKind,
        //                  inputOffset, inputCount}, then one packed reference register.
        return new int[]{1, 3, 0, Isa.INVOKE_V, 0, -1, 0, 9, 1, 0};
    }

    public static void main(String[] args) {
        FakePool pool = new FakePool();
        pool.sites = validSites();
        Context ctx = new Context(null);
        ProgramState state = ProgramState.create(ctx, pool, 4);
        if (state.sites.length != 1 || state.sites[0].siteId != 3 || state.sites[0].opVpc != 0)
            throw new AssertionError("site metadata not parsed");
        if (state.sites[0].inputCount() != 1 || state.sites[0].input(0) != 0)
            throw new AssertionError("site inputs not parsed");
        if (state.abi != RuntimeAbi.MAJOR || state.wCount != 1 || state.rCount != 2)
            throw new AssertionError("ABI/frame metadata not bound");

        state.checkFrame(new Frame(1, 2));
        state.checkFrame(new Frame(9, 9));      // arena lease may hand back a wider frame
        expectFrameRejected(state, new Frame(0, 2));
        expectFrameRejected(state, new Frame(1, 1));

        AdapterEntry entry = new AdapterEntry(3, RuntimeAbi.MAJOR, ProgramStateCheck.class, "adapter", "abc");
        if (!state.publish(0, entry)) throw new AssertionError("first publish rejected");
        if (state.publish(0, new AdapterEntry(3, RuntimeAbi.MAJOR, null, "other", "def")))
            throw new AssertionError("second publish overwrote a complete entry");
        if (state.adapter(0) != entry) throw new AssertionError("published entry not visible");

        FakePool other = new FakePool();
        other.sites = validSites();
        ProgramState second = ProgramState.create(ctx, other, 4);
        if (second.adapter(0) != null) throw new AssertionError("cache leaked across pools");
        if (second == state) throw new AssertionError("state leaked across pools");

        expectReject(poolWith(p -> p.abi = RuntimeAbi.MAJOR + 1), "unknown ABI");
        expectReject(poolWith(p -> p.features = RuntimeAbi.FEATURE_TYPED_INVOKE), "unsupported feature");
        expectReject(poolWith(p -> p.generator = "facet-vm/1"), "mixed generator");
        expectReject(poolWith(p -> p.legacyAbi = true), "legacy pool");
        expectReject(poolWith(p -> p.sites = null), "missing table");
        expectReject(poolWith(p -> p.sites = new int[0]), "empty table");
        expectReject(poolWith(p -> p.sites = new int[]{-1}), "negative count");
        expectReject(poolWith(p -> p.sites = new int[]{2, 3, 0, Isa.INVOKE_V, 0, -1, 0, 9, 1, 0}),
                "truncated table");
        expectReject(poolWith(p -> p.sites = new int[]{1, 3, 0, Isa.INVOKE_V + 1, 0, -1, 0, 9, 1, 0}),
                "opcode mismatch");
        expectReject(poolWith(p -> p.sites = new int[]{1, 3, 0, Isa.INVOKE_V, 9, -1, 0, 9, 1, 0}),
                "constant out of range");
        expectReject(poolWith(p -> p.sites = new int[]{1, 3, 0, Isa.INVOKE_V, 0, -1, 1, 9, 1, 0}),
                "void destination");
        expectReject(poolWith(p -> p.sites = new int[]{1, 3, 0, Isa.INVOKE_V, 0, 10, 0, 9, 1, 0}),
                "unknown result kind");
        expectReject(poolWith(p -> p.sites = new int[]{1, 3, 0, Isa.INVOKE_V, 0, 9, 2, 9, 1, 0}),
                "destination out of range");
        expectReject(poolWith(p -> p.sites = new int[]{1, 3, 0, Isa.INVOKE_V, 0, -1, 0, 10, 1, 0}),
                "non-contiguous inputs");
        expectReject(poolWith(p -> p.sites = new int[]{1, 3, 0, Isa.INVOKE_V, 0, -1, 0, 9, 1, 8}),
                "input out of range");
        expectReject(poolWith(p -> p.sites = new int[]{1, 3, 0, Isa.INVOKE_V, 0, -1, 0, 9, 0, 7}),
                "trailing metadata");
        expectReject(poolWith(p -> p.sites = new int[]{2,
                3, 0, Isa.INVOKE_V, 0, -1, 0, 17, 1, 0,
                3, 0, Isa.INVOKE_V, 0, -1, 0, 18, 1, 0}), "duplicate site");
        expectReject(poolWith(p -> p.code = new int[]{Isa.INVOKE_V ^ 1}), "bad program word");

        System.out.println("ProgramState check passed: site validation, ABI rejection, adapter CAS");
    }

    private static FakePool poolWith(java.util.function.Consumer<FakePool> mutation) {
        FakePool p = new FakePool();
        p.sites = validSites();
        mutation.accept(p);
        return p;
    }

    private static void expectReject(FakePool pool, String what) {
        try {
            ProgramState.create(new Context(null), pool, 4);
            throw new AssertionError("accepted " + what);
        } catch (IllegalStateException expected) {
            if (expected.getMessage() == null || !expected.getMessage().startsWith("facet-vm:"))
                throw new AssertionError(what + " rejected without a clear facet-vm message", expected);
        }
    }

    private static void expectFrameRejected(ProgramState state, Frame frame) {
        try {
            state.checkFrame(frame);
            throw new AssertionError("accepted a narrow frame");
        } catch (IllegalStateException expected) {
            if (!expected.getMessage().startsWith("facet-vm:")) throw expected;
        }
    }
}
