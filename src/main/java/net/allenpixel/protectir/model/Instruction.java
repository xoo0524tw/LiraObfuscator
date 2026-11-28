package net.allenpixel.protectir.model;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Immutable SSA instruction with typed operands, effects, policy provenance, and fault metadata. */
public final class Instruction {
    public enum Cond {
        EQ, NE, LT, GE, GT, LE
    }

    public final int id;
    public final IrOp op;
    public final Value result;                 // nullable for void / terminators
    public final List<Value> operands;         // ordered operands (for PHI, parallel to phiPredBlocks)
    private final int[] phiPredBlocks;         // non-null only for PHI (immutable via accessors)
    public final int sourcePc;
    public final Set<Effect> effects;
    public final PolicyMetadata policy;
    public final ExceptionSite exceptionSite;  // nullable if cannot throw or no active try

    // Op-specific constant / symbolic metadata
    public final int intArg;       // CONST_I32, CONST_F32 raw bits, NEW_PRIM_ARRAY atype, MULTI_NEW_ARRAY dims, PARAM index
    public final long longArg;     // CONST_I64, CONST_F64 raw bits
    private final byte[] rawUtf8;  // CONST_STRING modified UTF-8 bytes (nullable, immutable via accessors)
    public final String owner;     // class internal name / field owner / call owner / type name
    public final String name;      // member name
    public final String desc;      // member / array descriptor
    public final boolean isInterface;
    public final Cond cond;        // IF_ZERO / IF_ICMP / IF_ACMP
    private final int[] targets;   // GOTO: [t]; IF_*: [trueT, falseT]; SWITCH: [defaultT, case0T, case1T, ...]
    private final int[] switchKeys; // SWITCH sorted keys (parallel to targets[1..])

    private Instruction(Builder b) {
        this.id = b.id;
        this.op = Objects.requireNonNull(b.op, "op");
        this.result = b.result;
        this.operands = Collections.unmodifiableList(List.copyOf(b.operands));
        this.phiPredBlocks = b.phiPredBlocks == null ? null : b.phiPredBlocks.clone();
        this.sourcePc = b.sourcePc;
        this.effects = Collections.unmodifiableSet(b.effects.isEmpty() ? EnumSet.noneOf(Effect.class) : EnumSet.copyOf(b.effects));
        this.policy = Objects.requireNonNull(b.policy, "policy");
        this.exceptionSite = b.exceptionSite;
        this.intArg = b.intArg;
        this.longArg = b.longArg;
        this.rawUtf8 = b.rawUtf8 == null ? null : b.rawUtf8.clone();
        this.owner = b.owner;
        this.name = b.name;
        this.desc = b.desc;
        this.isInterface = b.isInterface;
        this.cond = b.cond;
        this.targets = b.targets == null ? null : b.targets.clone();
        this.switchKeys = b.switchKeys == null ? null : b.switchKeys.clone();
    }

    public boolean mayThrow() {
        return effects.contains(Effect.MAY_THROW);
    }

    public boolean isPure() {
        return effects.isEmpty();
    }

    public boolean hasPhiPredBlocks() { return phiPredBlocks != null; }
    public int phiPredCount() { return phiPredBlocks == null ? 0 : phiPredBlocks.length; }
    public int phiPredAt(int index) { return phiPredBlocks[index]; }
    public int[] phiPredBlocksCopy() { return phiPredBlocks == null ? null : phiPredBlocks.clone(); }

    public boolean hasRawUtf8() { return rawUtf8 != null; }
    public int rawUtf8Length() { return rawUtf8 == null ? 0 : rawUtf8.length; }
    public byte[] rawUtf8Copy() { return rawUtf8 == null ? null : rawUtf8.clone(); }

    public boolean hasTargets() { return targets != null; }
    public int targetCount() { return targets == null ? 0 : targets.length; }
    public int targetAt(int index) { return targets[index]; }
    public int[] targetsCopy() { return targets == null ? null : targets.clone(); }

    public boolean hasSwitchKeys() { return switchKeys != null; }
    public int switchKeyCount() { return switchKeys == null ? 0 : switchKeys.length; }
    public int switchKeyAt(int index) { return switchKeys[index]; }
    public int[] switchKeysCopy() { return switchKeys == null ? null : switchKeys.clone(); }

    public static Builder builder(int id, IrOp op, int sourcePc, PolicyMetadata policy) {
        return new Builder(id, op, sourcePc, policy);
    }

    public static final class Builder {
        private final int id;
        private final IrOp op;
        private final int sourcePc;
        private final PolicyMetadata policy;
        private Value result;
        private List<Value> operands = List.of();
        private int[] phiPredBlocks;
        private final EnumSet<Effect> effects = EnumSet.noneOf(Effect.class);
        private ExceptionSite exceptionSite;
        private int intArg;
        private long longArg;
        private byte[] rawUtf8;
        private String owner;
        private String name;
        private String desc;
        private boolean isInterface;
        private Cond cond;
        private int[] targets;
        private int[] switchKeys;

        private Builder(int id, IrOp op, int sourcePc, PolicyMetadata policy) {
            this.id = id;
            this.op = op;
            this.sourcePc = sourcePc;
            this.policy = policy;
        }

        public Builder result(Value v) { this.result = v; return this; }
        public Builder operands(Value... vs) { this.operands = Arrays.asList(vs); return this; }
        public Builder operands(List<Value> vs) { this.operands = vs; return this; }
        public Builder phiPreds(int[] preds) { this.phiPredBlocks = preds; return this; }
        public Builder effect(Effect... es) { Collections.addAll(this.effects, es); return this; }
        public Builder exceptionSite(ExceptionSite site) { this.exceptionSite = site; return this; }
        public Builder intArg(int v) { this.intArg = v; return this; }
        public Builder longArg(long v) { this.longArg = v; return this; }
        public Builder rawUtf8(byte[] v) { this.rawUtf8 = v; return this; }
        public Builder member(String owner, String name, String desc, boolean isInterface) {
            this.owner = owner; this.name = name; this.desc = desc; this.isInterface = isInterface; return this;
        }
        public Builder typeOwner(String owner) { this.owner = owner; return this; }
        public Builder desc(String desc) { this.desc = desc; return this; }
        public Builder cond(Cond c) { this.cond = c; return this; }
        public Builder targets(int... ts) { this.targets = ts; return this; }
        public Builder switchKeys(int[] keys) { this.switchKeys = keys; return this; }

        public Instruction build() { return new Instruction(this); }
    }
}
