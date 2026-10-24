package net.allenpixel.vmrt;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

/** Focused T4/T5 check: ProgramState parses and validates the pool site table and the
 *  typed-adapter name table, rejects mixed or corrupt contracts before execution, and
 *  publishes only complete adapter entries. T5 adds the adapter-name contract: a typed
 *  site needs a well-formed name, a legacy site must not carry one, and the first dispatch
 *  resolves the adapter against the caller's Lookup as an exact (Frame)void static. */
public final class ProgramStateCheck {
    private static final int KEY = 0x5A5A5A5A;
    /** Mirrors VmEncoder.encryptString so this runtime-side check stays self-contained. */
    private static String encrypt(String plain, int key, int salt) {
        StringBuilder b = new StringBuilder(plain.length());
        for (int i = 0; i < plain.length(); i++)
            b.append((char) (plain.charAt(i) ^ (Isa.ks(key, i + salt) >>> 16)));
        return b.toString();
    }

    static final class FakePool implements Pool {
        int abi = RuntimeAbi.MAJOR;
        int features = RuntimeAbi.FEATURE_SITES;
        String generator = RuntimeAbi.GENERATOR;
        boolean legacyAbi, noAdapters;
        int wCount = 1, rCount = 2;
        int[] sites, code = {Isa.INVOKE_V ^ KEY};
        Object[] consts = {null, null};
        String[] adapters = new String[0];

        public int abi() {
            if (legacyAbi) throw new AbstractMethodError();
            return abi;
        }
        public int features() { return features; }
        public String generator() { return generator; }
        public int wCount(int codeId) { return wCount; }
        public int rCount(int codeId) { return rCount; }
        public int[] sites(int codeId) { return sites; }
        public String[] adapters(int codeId) {
            if (noAdapters) throw new AbstractMethodError();
            return adapters;
        }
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

    /** One typed site: the TYPED_INVOKE word at vpc 0 with site id 3. */
    private static int[] typedSites() {
        return new int[]{1, 3, 0, Isa.TYPED_INVOKE, 0, -1, 0, 9, 1, 0};
    }

    /** The check class itself owns the adapter, so findStatic from its Lookup resolves it. */
    static void t$probe(Frame f) { f.w[0] = 42; }

    public static void main(String[] args) {
        FakePool pool = new FakePool();
        pool.sites = validSites();
        Context ctx = new Context(null);
        ProgramState state = ProgramState.create(ctx, pool, 4);
        if (state.sites.length != 1 || state.sites[0].siteId != 3 || state.sites[0].opVpc != 0)
            throw new AssertionError("site metadata not parsed");
        if (state.sites[0].inputCount() != 1 || state.sites[0].input(0) != 0)
            throw new AssertionError("site inputs not parsed");
        if (state.sites[0].adapterName != null)
            throw new AssertionError("legacy site grew an adapter name");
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

        // ---- T5: typed site metadata and the adapter-name contract ----
        FakePool typed = new FakePool();
        typed.features = RuntimeAbi.FEATURE_SITES | RuntimeAbi.FEATURE_TYPED_INVOKE;
        typed.sites = typedSites();
        typed.code = new int[]{Isa.TYPED_INVOKE ^ KEY};
        typed.adapters = new String[]{encrypt("t$probe", 1 + 4, 0)};
        ProgramState typedState = ProgramState.create(new Context(MethodHandles.lookup()), typed, 4);
        if (typedState.sites[0].adapterName == null || !typedState.sites[0].adapterName.equals("t$probe"))
            throw new AssertionError("typed site lost its adapter name");
        if (typedState.siteIndexOf(3) != 0) throw new AssertionError("siteIndexOf missed the typed site");
        try {
            typedState.siteIndexOf(4);
            throw new AssertionError("siteIndexOf accepted a foreign site id");
        } catch (IllegalStateException expected) { }

        // A legacy pool (no feature bit) must never ship a typed site.
        FakePool sneaky = new FakePool();
        sneaky.sites = typedSites();
        sneaky.code = new int[]{Isa.TYPED_INVOKE ^ KEY};
        expectReject(sneaky, "typed site without the feature bit");
        // A pool declaring the feature must implement the accessor.
        FakePool featureWithoutTable = new FakePool();
        featureWithoutTable.features = RuntimeAbi.FEATURE_SITES | RuntimeAbi.FEATURE_TYPED_INVOKE;
        featureWithoutTable.sites = validSites();
        featureWithoutTable.noAdapters = true;
        expectReject(featureWithoutTable, "feature bit without an adapters accessor");
        // Table shape: length must match the site rows.
        expectReject(poolWithAdapters(new String[0]), "adapter table shorter than the site rows");
        expectReject(poolWithAdapters(new String[]{"", ""}), "adapter table longer than the site rows");
        // A typed site with an empty or malformed name fails closed.
        expectReject(poolWithTypedAdapters(new String[]{""}), "typed site without a name");
        expectReject(poolWithTypedAdapters(new String[]{encrypt("bad/name", 5, 0)}),
                "typed site with a malformed name");
        // A legacy site must not carry a name.
        FakePool namedLegacy = new FakePool();
        namedLegacy.features = RuntimeAbi.FEATURE_SITES | RuntimeAbi.FEATURE_TYPED_INVOKE;
        namedLegacy.sites = validSites();
        namedLegacy.adapters = new String[]{encrypt("t$somewhere", 5, 0)};
        expectReject(namedLegacy, "legacy site carrying an adapter name");

        // First dispatch resolves the caller adapter and publishes a complete entry.
        AdapterEntry resolved = typedState.resolveAdapter(0,
                new Context(MethodHandles.lookup()));
        MethodHandle handle = (MethodHandle) resolved.adapter;
        Frame f = new Frame(1, 2);
        try {
            handle.invokeExact(f);
        } catch (Throwable t) {
            throw new AssertionError("adapter invocation failed", t);
        }
        if (f.w[0] != 42) throw new AssertionError("adapter did not run");
        if (typedState.adapter(0) != resolved) throw new AssertionError("resolved entry not cached");

        // An unresolvable name is a linkage error, not a silent miss.
        FakePool missing = new FakePool();
        missing.features = RuntimeAbi.FEATURE_SITES | RuntimeAbi.FEATURE_TYPED_INVOKE;
        missing.sites = typedSites();
        missing.code = new int[]{Isa.TYPED_INVOKE ^ KEY};
        missing.adapters = new String[]{encrypt("t$absent", 5, 0)};
        ProgramState missingState = ProgramState.create(new Context(MethodHandles.lookup()), missing, 4);
        try {
            missingState.resolveAdapter(0, new Context(MethodHandles.lookup()));
            throw new AssertionError("resolved a nonexistent adapter");
        } catch (NoSuchMethodError expected) { }

        // A handle of the wrong type never enters the cache: the resolved descriptor is
        // exactly (Frame)V, so invokeExact would have failed above otherwise.
        expectReject(poolWith(p -> p.abi = RuntimeAbi.MAJOR + 1), "unknown ABI");
        expectReject(poolWith(p -> p.features = 1 << 3), "unsupported feature");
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

        System.out.println("ProgramState check passed: site and adapter-name validation, "
                + "ABI rejection, adapter CAS, typed resolve/invokeExact");
    }

    /** A pool with one legacy site and a one-row adapter table of the given contents. */
    private static FakePool poolWithAdapters(String[] names) {
        FakePool p = new FakePool();
        p.features = RuntimeAbi.FEATURE_SITES | RuntimeAbi.FEATURE_TYPED_INVOKE;
        p.sites = validSites();
        p.adapters = names;
        return p;
    }

    /** A pool with one TYPED_INVOKE site and a one-row adapter table of the given contents. */
    private static FakePool poolWithTypedAdapters(String[] names) {
        FakePool p = new FakePool();
        p.features = RuntimeAbi.FEATURE_SITES | RuntimeAbi.FEATURE_TYPED_INVOKE;
        p.sites = typedSites();
        p.code = new int[]{Isa.TYPED_INVOKE ^ KEY};
        p.adapters = names;
        return p;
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
