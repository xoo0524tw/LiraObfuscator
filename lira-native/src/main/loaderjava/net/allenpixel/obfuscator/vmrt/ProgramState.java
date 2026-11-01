package net.allenpixel.obfuscator.vmrt;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandleInfo;
import java.lang.invoke.MethodType;
import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Verified metadata owned by one caller Context, actual Pool and codeId. Only complete
 *  successful adapters are published; invocation state and failures never enter the cache. */
public final class ProgramState {
    private static final int HEADER = 1;
    private static final int ROW = 8;
    private static final MethodType ADAPTER_TYPE = MethodType.methodType(void.class, Frame.class);

    public final Context caller;
    public final Pool pool;
    public final int codeId;
    public final int abi;
    public final int wCount;
    public final int rCount;
    final int opcodeKey;
    private final int checksum;
    private final int[] code;
    private final SiteSpec[] sites;
    private final int[] typedSiteAtPc;
    private final AtomicLong entries = new AtomicLong();
    private final AtomicReferenceArray<AdapterEntry> adapters;
    private volatile Object[] resolvedConstants;

    private ProgramState(Context caller, Pool pool, int codeId, int abi, int wCount, int rCount,
                         int opcodeKey, int checksum, int[] code, SiteSpec[] sites) {
        this.caller = caller;
        this.pool = pool;
        this.codeId = codeId;
        this.abi = abi;
        this.wCount = wCount;
        this.rCount = rCount;
        this.opcodeKey = opcodeKey;
        this.checksum = checksum;
        this.code = code;
        this.sites = sites;
        boolean typed = false;
        for (SiteSpec site : sites) typed |= isTyped(site.vmOpcode);
        // The verified code length bounds memory independently of opaque site IDs.
        // Zero is a non-typed PC; ordinals use index+1. Never rewrite code operands
        // or weaken the checksum/dispatch-identity contracts to obtain a fast lookup.
        this.typedSiteAtPc = typed ? new int[code.length] : null;
        if (typed) for (int i = 0; i < sites.length; i++) {
            SiteSpec site = sites[i];
            if (isTyped(site.vmOpcode)) typedSiteAtPc[site.opVpc] = i + 1;
        }
        this.adapters = new AtomicReferenceArray<AdapterEntry>(sites.length);
    }

    static ProgramState create(Context caller, Pool pool, int codeId) {
        if (caller == null || caller.lookup == null || pool == null || codeId < 0)
            throw invalid("missing caller/Pool or invalid code id");
        int abi, features;
        String generator;
        try {
            abi = pool.abi();
            features = pool.features();
            generator = pool.generator();
        } catch (AbstractMethodError legacy) {
            throw new IllegalStateException("lira-vm: legacy Pool paired with an ABI-aware runtime", legacy);
        }
        RuntimeAbi.check(abi, features, generator);
        // A shared parent runtime may serve child callers, but its Pool and Frame must
        // still be the matching injected pair. No global child-loader map is needed.
        if (pool.getClass().getClassLoader() != Frame.class.getClassLoader())
            throw invalid("Pool and Frame were defined by different class loaders");
        if ((features & (RuntimeAbi.FEATURE_TYPED_INVOKE | RuntimeAbi.FEATURE_TYPED_FIELD)) != 0) {
            try {
                Class<?> callerFrame = Class.forName(Frame.class.getName(), false,
                        caller.lookup.lookupClass().getClassLoader());
                if (callerFrame != Frame.class) throw invalid("caller resolves a different Frame identity");
            } catch (ClassNotFoundException e) {
                throw invalid("caller cannot resolve the runtime Frame identity");
            }
        }
        int wCount = pool.wCount(codeId), rCount = pool.rCount(codeId);
        if (wCount < 0 || rCount < 0) throw invalid("negative frame shape for code " + codeId);
        int opcodeKey = pool.opcodeKey();
        int checksum = pool.checksum(codeId);
        int[] source = pool.code(codeId);
        if (source == null || source.length == 0) throw invalid("missing program for code " + codeId);
        int[] code = source.clone();
        // Every racing candidate must pass before publication. Execute the verified copy,
        // never a different accessor result obtained after verification (TOCTOU).
        if (Isa.streamSum(code) != checksum) throw invalid("vm integrity check failed for code " + codeId);
        String[] names = null;
        if ((features & (RuntimeAbi.FEATURE_TYPED_INVOKE | RuntimeAbi.FEATURE_TYPED_FIELD)) != 0) {
            try {
                String[] table = pool.adapters(codeId);
                if (table == null) throw invalid("typed features without an adapters table");
                names = table.clone();
            } catch (AbstractMethodError e) {
                throw new IllegalStateException("lira-vm: typed features without an adapters accessor", e);
            }
        }
        int[] table = pool.sites(codeId);
        if (table == null) throw invalid("missing site table for code " + codeId);
        Object[] consts = pool.consts(codeId);
        if (consts == null) throw invalid("missing constants for code " + codeId);
        SiteSpec[] sites = parse(table.clone(), code, opcodeKey, consts, names,
                pool.key(codeId), features, wCount, rCount);
        return new ProgramState(caller, pool, codeId, abi, wCount, rCount,
                opcodeKey, checksum, code, sites);
    }

    /** ADR-005 section 9: first-use verification precedes publication; entry 64, 128, ...
     *  recheck both the executing snapshot and the Pool stream against the pinned checksum.
     *  Low bits preserve the interval across signed overflow. Release does no such work. */
    int[] enter() {
        if ((entries.incrementAndGet() & 63L) == 0L) {
            int[] source = pool.code(codeId);
            if (source == null || pool.checksum(codeId) != checksum || pool.opcodeKey() != opcodeKey
                    || Isa.streamSum(source) != checksum || Isa.streamSum(code) != checksum)
                throw invalid("vm integrity check failed for code " + codeId);
        }
        return code;
    }

    /** Resolve at the original VM entry point, after Frame/integrity checks.
     *  Context supplies the canonical caller/Pool/codeId row even when several
     *  threads race here. Publish only success; a failed copy remains retryable.
     *  The array stays mutable for the existing per-caller lazy resolution. */
    Object[] constants() {
        Object[] cached = resolvedConstants;
        if (cached == null) {
            cached = caller.constants(pool, codeId);
            resolvedConstants = cached;
        }
        return cached;
    }

    private static SiteSpec[] parse(int[] rows, int[] code, int opcodeKey, Object[] consts,
                                    String[] names, int key, int features, int wCount, int rCount) {
        if (rows.length < HEADER || rows[0] < 0) throw invalid("missing or negative site count");
        int count = rows[0];
        long rowEnd = HEADER + (long) count * ROW;
        if (rowEnd > rows.length) throw invalid("truncated site table");
        if (names != null && names.length != count) throw invalid("adapter table does not cover every site row");
        boolean[] boundaries = new boolean[code.length];
        for (int pc = 0; pc < code.length; pc += instructionLength(code, pc, opcodeKey)) boundaries[pc] = true;
        boolean[] occupied = new boolean[code.length];
        SiteSpec[] sites = new SiteSpec[count];
        int previousSite = -1, expectedInput = (int) rowEnd;
        for (int i = 0; i < count; i++) {
            int row = HEADER + i * ROW;
            int siteId = rows[row], opVpc = rows[row + 1], op = rows[row + 2];
            int ci = rows[row + 3], dst = rows[row + 4], kind = rows[row + 5];
            int offset = rows[row + 6], n = rows[row + 7];
            if (siteId < 0 || siteId <= previousSite) throw invalid("site ids not strictly increasing");
            if (opVpc < 0 || opVpc >= code.length || !boundaries[opVpc] || occupied[opVpc]
                    || (code[opVpc] ^ opcodeKey) != op || !isSiteOpcode(op))
                throw invalid("site " + siteId + " opcode does not match the program");
            occupied[opVpc] = true;
            if (ci < 0 || ci >= consts.length) throw invalid("site constant out of range");
            checkDestination(siteId, dst, kind, wCount, rCount);
            if (offset != expectedInput || n < 0 || (long) offset + n > rows.length)
                throw invalid("site input range is not contiguous");
            int[] inputs = new int[n];
            for (int k = 0; k < n; k++) {
                int packed = rows[offset + k];
                int limit = (packed & 1) != 0 ? wCount : rCount;
                if (packed < 0 || (packed >>> 1) >= limit) throw invalid("site register out of range");
                inputs[k] = packed;
            }
            String name = adapterNameFor(names, i, op, features, key);
            if (isTyped(op)) {
                if (code[opVpc + 1] != siteId) throw invalid("typed operand does not match its site row");
                checkTypedConstant(op, consts[ci], kind, inputs);
            }
            sites[i] = new SiteSpec(siteId, opVpc, op, ci, dst, kind, inputs, name);
            previousSite = siteId;
            expectedInput += n;
        }
        if (expectedInput != rows.length) throw invalid("site table has trailing metadata");
        for (int pc = 0; pc < code.length; pc += instructionLength(code, pc, opcodeKey)) {
            if (isTyped(code[pc] ^ opcodeKey) && !occupied[pc])
                throw invalid("typed instruction has no site row");
        }
        return sites;
    }

    private static boolean isTyped(int op) { return op == Isa.TYPED_INVOKE || op == Isa.TYPED_FIELD; }

    private static boolean isSiteOpcode(int op) {
        return isTyped(op) || (op >= Isa.GETF_I && op <= Isa.INVOKE_W);
    }

    /** Decode boundaries, not arbitrary words that happen to look like typed opcodes. */
    private static int instructionLength(int[] code, int pc, int key) {
        int op = code[pc] ^ key;
        int n;
        if (op == Isa.TRAP || op == Isa.NOP || op == Isa.RET_V) n = 1;
        else if (op == Isa.GOTO || (op >= Isa.MENTER && op <= Isa.RET_A) || isTyped(op)) n = 2;
        else if (op == Isa.INVOKE_V || op == Isa.INVOKE_A || op == Isa.INVOKE_W
                || op == Isa.MULTINEWARR) {
            int prefix = op == Isa.INVOKE_V ? 3 : op == Isa.INVOKE_W ? 5 : 4;
            if (pc > code.length - prefix) throw invalid("truncated variable instruction");
            int count = code[pc + prefix - 1];
            if (count < 0 || count > code.length - pc - prefix) throw invalid("invalid instruction arity");
            n = prefix + count;
        } else if (op == Isa.LADD_I || op == Isa.LSUB_I) n = 5;
        else if (op == Isa.LCONST || op == Isa.DCONST
                || (op >= Isa.IADD && op <= Isa.FREM)
                || (op >= Isa.DADD && op <= Isa.DREM)
                || (op >= Isa.LCMP && op <= Isa.DCMPL)
                || (op >= Isa.IF_ICMP_EQ && op <= Isa.IF_ACMP_NE)
                || (op >= Isa.GETF_I && op <= Isa.PUTF_A)
                || (op >= Isa.AGET_I && op <= Isa.APUT_A)
                || op == Isa.NEWARR || op == Isa.INSTANCEOF
                || (op >= Isa.IADD_I && op <= Isa.IUSHR_I)
                || (op >= Isa.IF_IMM_EQ && op <= Isa.IF_IMM_LE)) n = 4;
        else if ((op >= Isa.ICONST && op <= Isa.DMOV) || op == Isa.FNEG || op == Isa.DNEG
                || (op >= Isa.I2L && op <= Isa.IINC) || (op >= Isa.IFZ_EQ && op <= Isa.IFZ_LE)
                || (op >= Isa.IFNULL && op <= Isa.LSWITCH) || (op >= Isa.GETS_I && op <= Isa.PUTS_A)
                || op == Isa.ALEN || op == Isa.NEW || op == Isa.CHECKCAST
                || op == Isa.INEG || op == Isa.LNEG) n = 3;
        else throw invalid("unknown vm opcode " + op);
        if (pc > code.length - n) throw invalid("truncated vm instruction");
        return n;
    }

    private static String adapterNameFor(String[] names, int index, int op, int features, int key) {
        int required = op == Isa.TYPED_INVOKE ? RuntimeAbi.FEATURE_TYPED_INVOKE
                : op == Isa.TYPED_FIELD ? RuntimeAbi.FEATURE_TYPED_FIELD : 0;
        if (required != 0 && ((features & required) == 0 || names == null))
            throw invalid("typed site lacks its required feature");
        if (names == null) return null;
        String cipher = names[index];
        String name = cipher == null ? "" : VM.decrypt(cipher, key + 4, index);
        if (required == 0) {
            if (!name.isEmpty()) throw invalid("legacy site carries an adapter name");
            return null;
        }
        if (name.isEmpty()) throw invalid("typed site has no adapter name");
        for (int k = 0; k < name.length(); k++) {
            char c = name.charAt(k);
            if (!(c >= 'A' && c <= 'Z') && !(c >= 'a' && c <= 'z') && !(c >= '0' && c <= '9')
                    && c != '$' && c != '_') throw invalid("malformed adapter name");
        }
        return name;
    }

    /** Check the target's descriptor/kind without resolving or initializing optional types.
     *  This prevents an invoke row being relabelled as a field row (and vice versa). */
    private static void checkTypedConstant(int op, Object constant, int dstKind, int[] inputs) {
        if (!(constant instanceof Object[])) throw invalid("typed site lacks a member constant");
        Object[] spec = ((Object[]) constant).clone();
        if (spec.length != 5 || !(spec[0] instanceof Integer) || !(spec[1] instanceof String)
                || !(spec[2] instanceof String) || !(spec[3] instanceof String))
            throw invalid("malformed typed member constant");
        int kind = ((Integer) spec[0]).intValue();
        String desc = (String) spec[3];
        if (op == Isa.TYPED_INVOKE) {
            if (kind != Isa.CALL_STATIC && kind != Isa.CALL_VIRTUAL && kind != Isa.CALL_ITF)
                throw invalid("typed invoke has an unsupported call kind");
            if (desc.length() < 3 || desc.charAt(0) != '(') throw invalid("invalid invoke descriptor");
            int input = 0;
            if (kind != Isa.CALL_STATIC) checkInput(inputs, input++, 9);
            int pos = 1;
            while (pos < desc.length() && desc.charAt(pos) != ')') {
                checkInput(inputs, input++, Isa.kindOf(desc.charAt(pos)));
                pos = typeEnd(desc, pos, false);
            }
            if (pos >= desc.length() - 1 || input != inputs.length) throw invalid("invoke inputs disagree");
            pos++;
            int result = desc.charAt(pos) == 'V' ? 0 : Isa.kindOf(desc.charAt(pos));
            // JVM invocation results Z/B/C/S occupy an int stack slot. The lifter
            // therefore records K_I even though the member descriptor stays narrow.
            boolean narrowInt = dstKind == 5 && result >= 1 && result <= 4;
            if (typeEnd(desc, pos, true) != desc.length() || (result != dstKind && !narrowInt))
                throw invalid("invoke result disagrees with site");
        } else {
            if (kind < Isa.FLD_GET || kind > Isa.SFLD_PUT || typeEnd(desc, 0, false) != desc.length())
                throw invalid("invalid typed field kind/descriptor");
            boolean put = kind == Isa.FLD_PUT || kind == Isa.SFLD_PUT;
            boolean instance = kind == Isa.FLD_GET || kind == Isa.FLD_PUT;
            int fieldKind = Isa.kindOf(desc.charAt(0));
            if (dstKind != (put ? 0 : fieldKind) || inputs.length != (put ? 1 : 0) + (instance ? 1 : 0))
                throw invalid("field operands disagree with site");
            // Direct PUTF program order is value, receiver; erased bridges remain legacy.
            if (put) checkInput(inputs, 0, fieldKind);
            if (instance) checkInput(inputs, put ? 1 : 0, 9);
        }
    }

    private static void checkInput(int[] inputs, int index, int kind) {
        if (index >= inputs.length || (inputs[index] & 1) != (kind == 9 ? 0 : 1))
            throw invalid("typed input family disagrees with descriptor");
    }

    private static int typeEnd(String desc, int pos, boolean allowVoid) {
        if (pos >= desc.length()) throw invalid("truncated descriptor");
        char c = desc.charAt(pos++);
        if (c == '[') {
            while (pos < desc.length() && desc.charAt(pos) == '[') pos++;
            return typeEnd(desc, pos, false);
        }
        if (c == 'L') {
            int end = desc.indexOf(';', pos);
            if (end <= pos) throw invalid("invalid reference descriptor");
            return end + 1;
        }
        if ("ZBCSIJFD".indexOf(c) >= 0 || (allowVoid && c == 'V')) return pos;
        throw invalid("invalid descriptor kind");
    }

    private static void checkDestination(int siteId, int dst, int kind, int wc, int rc) {
        if (kind == 0) {
            if (dst != -1) throw invalid("void site " + siteId + " has a destination");
        } else if (kind < 1 || kind > 9 || dst < 0 || dst >= (kind == 9 ? rc : wc)) {
            throw invalid("site " + siteId + " destination out of range or unknown kind");
        }
    }

    void checkFrame(Frame frame) {
        if (frame == null || frame.w.length < wCount || frame.r.length < rCount)
            throw invalid("frame shape does not match code " + codeId);
    }

    public int siteCount() { return sites.length; }
    public SiteSpec site(int index) { return sites[index]; }

    int siteIndexOf(int siteId) {
        int lo = 0, hi = sites.length - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            int id = sites[mid].siteId;
            if (id == siteId) return mid;
            if (id < siteId) lo = mid + 1; else hi = mid - 1;
        }
        throw invalid("no site row for typed dispatch at pc " + siteId);
    }

    /** Called outside the user exception handler: corruption is not a target Throwable. */
    int dispatchIndex(int pc, int op, int siteId) {
        if (typedSiteAtPc == null || !isTyped(op) || pc < 0 || pc >= typedSiteAtPc.length)
            throw invalid("typed dispatch identity disagrees with site row");
        int ordinal = typedSiteAtPc[pc];
        if (ordinal <= 0 || ordinal > sites.length)
            throw invalid("typed dispatch identity disagrees with site row");
        int index = ordinal - 1;
        SiteSpec spec = sites[index];
        if (spec.siteId != siteId || spec.vmOpcode != op || spec.opVpc != pc)
            throw invalid("typed dispatch identity disagrees with site row");
        return index;
    }

    AdapterEntry adapter(int index) {
        AdapterEntry entry = adapters.get(index);
        if (entry != null) checkEntry(index, entry);
        return entry;
    }

    AdapterEntry resolveAdapter(int index, Context ctx) {
        if (ctx != caller) throw invalid("adapter resolved with a different caller Context");
        SiteSpec spec = sites[index];
        if (spec.adapterName == null) throw invalid("legacy site cannot resolve an adapter");
        AdapterEntry cached = adapter(index);
        if (cached != null) return cached;
        try {
            MethodHandle handle = ctx.lookup.findStatic(ctx.lookup.lookupClass(), spec.adapterName, ADAPTER_TYPE);
            AdapterEntry entry = new AdapterEntry(this, spec, handle);
            publish(index, entry);
            return adapter(index);
        } catch (NoSuchMethodException e) {
            NoSuchMethodError error = new NoSuchMethodError(ctx.lookup.lookupClass().getName()
                    + '.' + spec.adapterName + ADAPTER_TYPE.toMethodDescriptorString());
            error.initCause(e);
            throw error;
        } catch (IllegalAccessException e) {
            IllegalAccessError error = new IllegalAccessError(e.getMessage());
            error.initCause(e);
            throw error;
        }
    }

    private void checkEntry(int index, AdapterEntry entry) {
        SiteSpec spec = sites[index];
        if (entry.program != this || entry.site != spec || entry.siteId != spec.siteId || entry.abi != abi
                || entry.receiver != caller.lookup.lookupClass() || entry.adapter == null
                || spec.adapterName == null || !ADAPTER_TYPE.equals(entry.adapter.type()))
            throw invalid("adapter entry belongs to a different caller/program/site/ABI");
    }

    boolean publish(int index, AdapterEntry entry) {
        if (entry == null) throw invalid("null adapter entry");
        checkEntry(index, entry);
        // Names alone are not authority. Reveal the direct member (no reflective method
        // enumeration, no target signature resolution) and reject ordinary user methods,
        // inherited members, adapted handles and wrong caller/descriptor identities.
        MethodHandleInfo info;
        try { info = caller.lookup.revealDirect(entry.adapter); }
        catch (IllegalArgumentException e) { throw invalid("adapter is not a direct caller member"); }
        int modifiers = info.getModifiers();
        int access = caller.lookup.lookupClass().isInterface() ? Modifier.PUBLIC : Modifier.PRIVATE;
        if (info.getReferenceKind() != MethodHandleInfo.REF_invokeStatic
                || info.getDeclaringClass() != entry.receiver || !info.getName().equals(entry.site.adapterName)
                || !ADAPTER_TYPE.equals(info.getMethodType()) || (modifiers & 0x1000) == 0
                || (modifiers & (Modifier.PUBLIC | Modifier.PROTECTED | Modifier.PRIVATE)) != access
                || (modifiers & (Modifier.SYNCHRONIZED | Modifier.NATIVE | Modifier.ABSTRACT)) != 0)
            throw invalid("adapter member identity or access flags disagree with site");
        return adapters.compareAndSet(index, null, entry);
    }

    private static IllegalStateException invalid(String detail) {
        return new IllegalStateException("lira-vm: " + detail);
    }
}
