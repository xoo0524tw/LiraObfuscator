package net.allenpixel.obfuscator.vmrt;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** Runtime-only T4/T5/T6/T7 contracts. Source is Java 8 compatible; no tool emitter is used. */
public final class ProgramStateCheck {
    static final int KEY = 0x5A5A5A5A;
    private static int checks;
    // javac emits a private static synthetic (Frame)V member, matching real adapters.
    private static final Consumer<Frame> PROBE = f -> f.w[0] = 42L;

    static String encrypt(String plain, int key, int salt) {
        StringBuilder b = new StringBuilder(plain.length());
        for (int i = 0; i < plain.length(); i++)
            b.append((char) (plain.charAt(i) ^ (Isa.ks(key, i + salt) >>> 16)));
        return b.toString();
    }

    static String adapterName(Class<?> owner) {
        String name = null;
        for (Method m : owner.getDeclaredMethods()) {
            if (m.isSynthetic() && m.getReturnType() == void.class
                    && java.util.Arrays.equals(m.getParameterTypes(), new Class<?>[]{Frame.class})) {
                if (name != null) throw new AssertionError("ambiguous test adapter");
                name = m.getName();
            }
        }
        if (name == null) throw new AssertionError("missing synthetic test adapter");
        return name;
    }

    static class FakePool implements Pool {
        int abi = RuntimeAbi.MAJOR, features = RuntimeAbi.FEATURE_SITES;
        String generator = RuntimeAbi.GENERATOR;
        boolean legacyAbi, noAdapters;
        int wCount = 1, rCount = 2;
        int[] sites = validSites();
        int[] code = {Isa.INVOKE_V ^ KEY, 0, 1, 0, Isa.RET_V ^ KEY};
        Object[] consts = {new Object[]{Isa.CALL_VIRTUAL, "java/lang/Object", "notify", "()V", null}, null};
        String[] adapters = new String[0];
        int expectedChecksum = Isa.streamSum(code);
        final AtomicInteger checksumReads = new AtomicInteger();

        public int abi() { if (legacyAbi) throw new AbstractMethodError(); return abi; }
        public int features() { return features; }
        public String generator() { return generator; }
        public int wCount(int codeId) { return wCount; }
        public int rCount(int codeId) { return rCount; }
        public int[] sites(int codeId) { return sites; }
        public String[] adapters(int codeId) { if (noAdapters) throw new AbstractMethodError(); return adapters; }
        public int[] code(int codeId) { return code; }
        public Object[] consts(int codeId) { return consts; }
        public int opcodeKey() { return KEY; }
        public int[] handlers(int codeId) { return new int[0]; }
        public int[] pcMap(int codeId) { int[] pcs = new int[code.length]; java.util.Arrays.fill(pcs, 3); return pcs; }
        public int excReg(int codeId) { return 1; }
        public int key(int codeId) { return 1; }
        public int checksum(int codeId) { checksumReads.incrementAndGet(); return expectedChecksum; }
        void seal() { expectedChecksum = Isa.streamSum(code); }
    }

    private static int[] validSites() {
        return new int[]{1, 3, 0, Isa.INVOKE_V, 0, -1, 0, 9, 1, 0};
    }

    static FakePool typedPool(int op, String adapter) {
        FakePool p = new FakePool();
        p.features |= op == Isa.TYPED_INVOKE ? RuntimeAbi.FEATURE_TYPED_INVOKE : RuntimeAbi.FEATURE_TYPED_FIELD;
        p.sites = new int[]{1, 3, 0, op, 0, 0, 5, 9, 0};
        p.code = new int[]{op ^ KEY, 3, Isa.RET_I ^ KEY, 0};
        p.consts = new Object[]{new Object[]{op == Isa.TYPED_INVOKE ? Isa.CALL_STATIC : Isa.SFLD_GET,
                "test/Target", "value", op == Isa.TYPED_INVOKE ? "()I" : "I", null}};
        p.adapters = new String[]{encrypt(adapter, 5, 0)};
        p.seal();
        return p;
    }

    private static Context context() { return new Context(MethodHandles.lookup()); }
    private static ProgramState create(FakePool p) { return ProgramState.create(context(), p, 4); }
    private static void ordinary(Frame f) { f.w[0] = -1; }
    private static Object wrongReturn(Frame f) { return f; }

    public static void main(String[] args) throws Throwable {
        legacyMetadataAndIsolation();
        typedInvokeAndField();
        directDispatchBoundsAndIdentity();
        narrowInvokeResults();
        typedFieldShapes();
        metadataRejections();
        entryIdentityAndFailures();
        integrityIntervalsAndSnapshot();
        System.out.println("ProgramState checks passed: " + checks);
    }

    private static void narrowInvokeResults() throws Throwable {
        String name = adapterName(ProgramStateCheck.class);
        for (char descriptor : new char[]{'Z', 'B', 'C', 'S'}) {
            FakePool normalized = typedPool(Isa.TYPED_INVOKE, name);
            ((Object[]) normalized.consts[0])[3] = "()" + descriptor;
            check(create(normalized).siteCount() == 1, "narrow invoke result occupies an int slot");
            FakePool exact = typedPool(Isa.TYPED_INVOKE, name);
            ((Object[]) exact.consts[0])[3] = "()" + descriptor;
            exact.sites[6] = Isa.kindOf(descriptor);
            check(create(exact).siteCount() == 1, "exact narrow kind remains valid");
        }
        for (String descriptor : new String[]{"()J", "()F", "()D", "()Ljava/lang/Object;", "()[I", "()V"})
            typedReject(Isa.TYPED_INVOKE, p -> ((Object[]) p.consts[0])[3] = descriptor);
    }

    private static void directDispatchBoundsAndIdentity() throws Throwable {
        String name = adapterName(ProgramStateCheck.class);
        for (int op : new int[]{Isa.TYPED_INVOKE, Isa.TYPED_FIELD}) {
            FakePool pool = typedPool(op, name);
            // Site identity is opaque. A high ID must not drive allocation size.
            pool.sites[1] = Integer.MAX_VALUE;
            pool.code[1] = Integer.MAX_VALUE;
            pool.seal();
            ProgramState state = create(pool);
            check(state.dispatchIndex(0, op, Integer.MAX_VALUE) == 0, "large opaque site identity");
            expect(IllegalStateException.class, () -> state.dispatchIndex(-1, op, Integer.MAX_VALUE));
            expect(IllegalStateException.class, () -> state.dispatchIndex(Integer.MAX_VALUE, op, Integer.MAX_VALUE));
            expect(IllegalStateException.class, () -> state.dispatchIndex(1, op, Integer.MAX_VALUE));
            expect(IllegalStateException.class, () -> state.dispatchIndex(0, Isa.NOP, Integer.MAX_VALUE));
            expect(IllegalStateException.class, () -> state.dispatchIndex(0,
                    op == Isa.TYPED_INVOKE ? Isa.TYPED_FIELD : Isa.TYPED_INVOKE, Integer.MAX_VALUE));
            expect(IllegalStateException.class, () -> state.dispatchIndex(0, op, 3));
            Field field = ProgramState.class.getDeclaredField("typedSiteAtPc");
            field.setAccessible(true);
            int[] slots = (int[]) field.get(state);
            int saved = slots[0];
            for (int invalid : new int[]{-1, 0, state.siteCount() + 1, Integer.MAX_VALUE}) {
                slots[0] = invalid;
                expect(IllegalStateException.class, () -> state.dispatchIndex(0, op, Integer.MAX_VALUE));
            }
            slots[0] = saved;
            check(state.dispatchIndex(0, op, Integer.MAX_VALUE) == 0, "restored dispatch identity");
        }
        ProgramState legacy = create(new FakePool());
        expect(IllegalStateException.class, () -> legacy.dispatchIndex(0, Isa.TYPED_INVOKE, 3));
    }

    private static void legacyMetadataAndIsolation() throws Throwable {
        FakePool pool = new FakePool();
        Context ctx = context();
        ProgramState state = ctx.program(pool, 4);
        check(state.siteCount() == 1 && state.site(0).siteId == 3 && state.site(0).opVpc == 0, "site identity");
        check(state.site(0).inputCount() == 1 && state.site(0).input(0) == 0, "site inputs");
        check(state.site(0).adapterName == null && state.abi == RuntimeAbi.MAJOR, "legacy ABI");
        state.checkFrame(new Frame(1, 2));
        state.checkFrame(new Frame(9, 9));
        expect(IllegalStateException.class, () -> state.checkFrame(new Frame(0, 2)));
        expect(IllegalStateException.class, () -> state.checkFrame(new Frame(1, 1)));
        check(ctx.program(pool, 4) == state, "same caller/Pool/codeId shares state");
        check(ctx.program(new FakePool(), 4) != state, "actual Pool identity");
        check(ctx.program(pool, 5) != state, "codeId identity");
        check(context().program(pool, 4) != state, "caller Context identity");
        Object[] constants = ctx.constants(pool, 4);
        check(constants != pool.consts && constants[0] != pool.consts[0], "copied constant templates");
        check(ctx.constants(pool, 4) == constants, "constant row winner reused");
        check(context().constants(pool, 4) != constants, "constant caller isolation");
        ((Object[]) constants[0])[0] = null;
        check(((Object[]) pool.consts[0])[0].equals(Isa.CALL_VIRTUAL), "template not resolved in place");
        pool.sites[1] = 999;
        check(state.site(0).siteId == 3, "site array cannot mutate published metadata");
        int[] inputs = {0};
        SiteSpec spec = new SiteSpec(3, 0, Isa.INVOKE_V, 0, -1, 0, inputs, null);
        inputs[0] = 100;
        check(spec.input(0) == 0, "SiteSpec owns its input snapshot");
        expect(IllegalStateException.class, () -> state.resolveAdapter(0, ctx));
    }

    private static void typedInvokeAndField() throws Throwable {
        String name = adapterName(ProgramStateCheck.class);
        for (int op : new int[]{Isa.TYPED_INVOKE, Isa.TYPED_FIELD}) {
            FakePool pool = typedPool(op, name);
            ProgramState state = create(pool);
            check(state.site(0).adapterName.equals(name), "typed name preserved");
            check(state.dispatchIndex(0, op, 3) == 0, "typed instruction identity");
            expect(IllegalStateException.class, () -> state.dispatchIndex(2, op, 3));
            expect(IllegalStateException.class, () -> state.dispatchIndex(0, op, 9));
            AdapterEntry entry = state.resolveAdapter(0, state.caller);
            check(state.adapter(0) == entry, "complete entry cached");
            check(!state.publish(0, entry), "CAS never overwrites winner");
            Frame f = new Frame(1, 2);
            entry.adapter.invokeExact(f);
            check(f.w[0] == 42, "exact adapter executes");
            Frame interpreted = new Frame(1, 2);
            VM.run(4, interpreted, pool, MethodHandles.lookup());
            check(interpreted.retW == 42, "VM dispatches typed opcode");
        }
    }

    private static void typedFieldShapes() throws Throwable {
        for (int field = Isa.FLD_GET; field <= Isa.SFLD_PUT; field++) {
            for (String desc : new String[]{"Z", "B", "C", "S", "I", "J", "F", "D", "Ljava/lang/Object;", "[I"}) {
                final FakePool p = typedPool(Isa.TYPED_FIELD, adapterName(ProgramStateCheck.class));
                boolean put = field == Isa.FLD_PUT || field == Isa.SFLD_PUT;
                boolean instance = field == Isa.FLD_GET || field == Isa.FLD_PUT;
                int kind = Isa.kindOf(desc.charAt(0));
                int n = (put ? 1 : 0) + (instance ? 1 : 0);
                p.sites = new int[9 + n];
                int[] header = {1, 3, 0, Isa.TYPED_FIELD, 0, put ? -1 : 0, put ? 0 : kind, 9, n};
                System.arraycopy(header, 0, p.sites, 0, header.length);
                if (put) p.sites[9] = kind == 9 ? 0 : 1;
                if (instance) p.sites[put ? 10 : 9] = 2;
                ((Object[]) p.consts[0])[0] = field;
                ((Object[]) p.consts[0])[3] = desc;
                p.code = put ? new int[]{Isa.TYPED_FIELD ^ KEY, 3, Isa.RET_V ^ KEY}
                        : new int[]{Isa.TYPED_FIELD ^ KEY, 3,
                            (kind == 9 ? Isa.RET_A : kind >= 6 ? Isa.RET_J + kind - 6 : Isa.RET_I) ^ KEY, 0};
                p.seal();
                ProgramState state = create(p);
                check(state.site(0).inputCount() == n, "field family operand shape");
                if (n > 0) {
                    p.sites[9] ^= 1;
                    expect(IllegalStateException.class, () -> create(p));
                }
            }
        }
    }

    private static void metadataRejections() throws Throwable {
        reject(p -> p.abi++);
        reject(p -> p.features = 1 << 3);
        reject(p -> p.features = 0);
        reject(p -> p.generator = "lira-vm/1");
        reject(p -> p.legacyAbi = true);
        reject(p -> p.wCount = -1);
        reject(p -> p.sites = null);
        reject(p -> p.sites = new int[0]);
        reject(p -> p.sites = new int[]{-1});
        reject(p -> p.sites[0] = 2);
        reject(p -> p.sites[3]++);
        reject(p -> p.sites[4] = 9);
        reject(p -> p.sites[5] = 0);
        reject(p -> p.sites[6] = 10);
        reject(p -> { p.sites[5] = 9; p.sites[6] = 2; });
        reject(p -> p.sites[7]++);
        reject(p -> p.sites[9] = 8);
        reject(p -> p.sites[8] = 0);
        reject(p -> p.code[0] ^= 1);
        // Valid checksum is not a substitute for opcode/operand/site consistency.
        reject(p -> { p.code = new int[]{999 ^ KEY}; p.seal(); });
        reject(p -> { p.code = new int[]{Isa.INVOKE_V ^ KEY}; p.seal(); });
        reject(p -> { p.code[2] = Integer.MAX_VALUE; p.seal(); });
        reject(p -> { p.sites = new int[]{2, 3, 0, Isa.INVOKE_V, 0, -1, 0, 17, 0,
                3, 0, Isa.INVOKE_V, 0, -1, 0, 17, 0}; });
        String name = adapterName(ProgramStateCheck.class);
        for (int op : new int[]{Isa.TYPED_INVOKE, Isa.TYPED_FIELD}) {
            typedReject(op, p -> p.features = RuntimeAbi.FEATURE_SITES);
            typedReject(op, p -> p.features = RuntimeAbi.FEATURE_SITES
                    | (op == Isa.TYPED_INVOKE ? RuntimeAbi.FEATURE_TYPED_FIELD : RuntimeAbi.FEATURE_TYPED_INVOKE));
            typedReject(op, p -> p.noAdapters = true);
            typedReject(op, p -> p.adapters = null);
            typedReject(op, p -> p.adapters = new String[0]);
            typedReject(op, p -> p.adapters = new String[]{"", ""});
            typedReject(op, p -> p.adapters[0] = "");
            typedReject(op, p -> p.adapters[0] = encrypt("bad/name", 5, 0));
            typedReject(op, p -> { p.code[1] = 9; p.seal(); });
            typedReject(op, p -> p.sites = new int[]{0});
            typedReject(op, p -> { p.sites[2] = 1; p.sites[3] = 3 ^ KEY; });
            typedReject(op, p -> ((Object[]) p.consts[0])[0] = op == Isa.TYPED_INVOKE ? Isa.SFLD_GET : Isa.CALL_STATIC);
            typedReject(op, p -> ((Object[]) p.consts[0])[3] = op == Isa.TYPED_INVOKE ? "()V" : "J");
            typedReject(op, p -> ((Object[]) p.consts[0])[3] = "[V");
            typedReject(op, p -> p.sites[6] = 9);
        }
        reject(p -> { p.features |= RuntimeAbi.FEATURE_TYPED_INVOKE; p.adapters = new String[]{encrypt(name, 5, 0)}; });
        // A stale checksum must not enter a Context cache; repairing the source permits retry.
        FakePool bad = typedPool(Isa.TYPED_FIELD, name);
        Context ctx = context();
        bad.expectedChecksum++;
        expect(IllegalStateException.class, () -> ctx.program(bad, 4));
        bad.seal();
        check(ctx.program(bad, 4) != null, "failed candidate not cached");
    }

    private static void entryIdentityAndFailures() throws Throwable {
        String name = adapterName(ProgramStateCheck.class);
        ProgramState state = create(typedPool(Isa.TYPED_INVOKE, name));
        AdapterEntry entry = state.resolveAdapter(0, state.caller);
        ProgramState other = create(typedPool(Isa.TYPED_INVOKE, name));
        expect(IllegalStateException.class, () -> other.publish(0, entry));
        expect(IllegalStateException.class, () -> state.resolveAdapter(0, context()));
        expect(IllegalStateException.class, () -> state.publish(0, null));
        MethodHandle wrongType = MethodHandles.lookup().findStatic(ProgramStateCheck.class, "wrongReturn",
                MethodType.methodType(Object.class, Frame.class));
        expect(IllegalStateException.class, () -> state.publish(0, new AdapterEntry(state, state.site(0), wrongType)));
        MethodHandle wrongName = MethodHandles.lookup().findStatic(ProgramStateCheck.class, "ordinary",
                MethodType.methodType(void.class, Frame.class));
        expect(IllegalStateException.class, () -> state.publish(0, new AdapterEntry(state, state.site(0), wrongName)));
        ProgramState userMethod = create(typedPool(Isa.TYPED_INVOKE, "ordinary"));
        expect(IllegalStateException.class, () -> userMethod.resolveAdapter(0, userMethod.caller));
        check(userMethod.adapter(0) == null, "ordinary member rejected, not cached");
        ProgramState missing = create(typedPool(Isa.TYPED_INVOKE, "t$absent"));
        expect(NoSuchMethodError.class, () -> missing.resolveAdapter(0, missing.caller));
        expect(NoSuchMethodError.class, () -> missing.resolveAdapter(0, missing.caller));
        check(missing.adapter(0) == null, "linkage failures not cached");
        ProgramState wrong = create(typedPool(Isa.TYPED_FIELD, "wrongReturn"));
        expect(NoSuchMethodError.class, () -> wrong.resolveAdapter(0, wrong.caller));
        for (Field field : AdapterEntry.class.getDeclaredFields()) {
            check(java.lang.reflect.Modifier.isFinal(field.getModifiers()), "entry field immutable");
            check(!Throwable.class.isAssignableFrom(field.getType()) && !field.getType().isArray(), "no invocation scratch");
        }
    }

    private static void integrityIntervalsAndSnapshot() throws Throwable {
        String name = adapterName(ProgramStateCheck.class);
        FakePool pool = typedPool(Isa.TYPED_FIELD, name);
        ProgramState state = create(pool);
        check(pool.checksumReads.get() == 1, "verified before publication");
        int[] snapshot = state.enter();
        pool.code[1] = 999;
        for (int i = 1; i < 63; i++) check(state.enter()[1] == 3, "unverified source never executed");
        check(snapshot != pool.code && pool.checksumReads.get() == 1, "entry 63 has no periodic check");
        expect(IllegalStateException.class, state::enter);
        check(pool.checksumReads.get() == 2, "entry 64 checks");
        pool.code[1] = 3;
        FakePool independent = typedPool(Isa.TYPED_INVOKE, name);
        ProgramState second = create(independent);
        second.enter();
        check(independent.checksumReads.get() == 1, "one program cannot advance another's tick");
        Field field = ProgramState.class.getDeclaredField("entries");
        field.setAccessible(true);
        AtomicLong counter = (AtomicLong) field.get(state);
        counter.set(Long.MAX_VALUE);
        state.enter();
        check(counter.get() == Long.MIN_VALUE && pool.checksumReads.get() == 3, "overflow uses low six bits");
        counter.set(127);
        snapshot[1] = 999;
        expect(IllegalStateException.class, state::enter);
        check(pool.checksumReads.get() == 4, "executing snapshot also checked");
    }

    private static void reject(Consumer<FakePool> mutation) throws Throwable {
        FakePool pool = new FakePool();
        mutation.accept(pool);
        expect(IllegalStateException.class, () -> create(pool));
    }

    private static void typedReject(int opcode, Consumer<FakePool> mutation) throws Throwable {
        FakePool pool = typedPool(opcode, adapterName(ProgramStateCheck.class));
        mutation.accept(pool);
        expect(IllegalStateException.class, () -> create(pool));
    }

    interface Action { void run() throws Throwable; }
    private static void expect(Class<? extends Throwable> type, Action action) throws Throwable {
        try { action.run(); }
        catch (Throwable failure) {
            if (!type.isInstance(failure)) throw new AssertionError("expected " + type.getName(), failure);
            if (failure instanceof IllegalStateException && (failure.getMessage() == null
                    || !failure.getMessage().startsWith("lira-vm:"))) throw new AssertionError("missing diagnostic", failure);
            checks++;
            return;
        }
        throw new AssertionError("expected " + type.getName());
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}
