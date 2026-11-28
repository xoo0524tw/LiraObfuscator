package net.allenpixel.protectir.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/** Immutable SSA IR representation of a single JVM method. */
public final class IrMethod {
    public static final int FORMAT_VERSION = 1;

    public final int formatVersion = FORMAT_VERSION;
    public final MethodIdentity identity;
    public final boolean isStatic;
    public final List<IrType> paramTypes;
    public final IrType returnType;
    public final List<Value> params;
    public final List<BasicBlock> blocks;
    public final int maxValueId;
    public final List<PolicyMetadata> deletionLedger;
    public final String irHash;

    public IrMethod(MethodIdentity identity, boolean isStatic, List<IrType> paramTypes, IrType returnType,
                    List<Value> params, List<BasicBlock> blocks, int maxValueId,
                    List<PolicyMetadata> deletionLedger) {
        this.identity = Objects.requireNonNull(identity, "identity");
        this.isStatic = isStatic;
        this.paramTypes = Collections.unmodifiableList(List.copyOf(paramTypes));
        this.returnType = Objects.requireNonNull(returnType, "returnType");
        this.params = Collections.unmodifiableList(List.copyOf(params));
        this.blocks = Collections.unmodifiableList(List.copyOf(blocks));
        this.maxValueId = maxValueId;
        this.deletionLedger = Collections.unmodifiableList(List.copyOf(deletionLedger));
        this.irHash = computeHash();
    }

    private String computeHash() {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            update(md, "protectir/" + formatVersion + "|" + identity.key() + "|" + identity.bodySha256
                    + "|" + isStatic + "|PT:" + paramTypes + "|RT:" + returnType);
            for (Value p : params) update(md, "|P:" + p.id + ":" + p.type + ":" + p.policy.canonicalDigestPart());
            for (BasicBlock b : blocks) {
                String excDesc = b.exceptionValue == null ? "-"
                        : (b.exceptionValue.id + ":" + b.exceptionValue.type + ":" + b.exceptionValue.policy.canonicalDigestPart());
                update(md, "|B:" + b.id + "@" + b.entryPc + ":" + b.isHandler + ":ex=" + excDesc
                        + ":" + b.normalSuccessors + ":" + b.exceptionalSuccessors);
                for (Instruction phi : b.phis) hashInsn(md, phi);
                for (Instruction insn : b.instructions) hashInsn(md, insn);
                hashInsn(md, b.terminator);
            }
            for (PolicyMetadata del : deletionLedger) update(md, "|DEL:" + del.canonicalDigestPart());
            return HexFormat.of().formatHex(md.digest());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to hash IrMethod", e);
        }
    }

    private static void hashInsn(MessageDigest md, Instruction insn) {
        StringBuilder sb = new StringBuilder();
        sb.append("|I:").append(insn.id).append(':').append(insn.op).append('@').append(insn.sourcePc);
        if (insn.result != null) {
            sb.append("->").append(insn.result.id).append(':').append(insn.result.type)
              .append(':').append(insn.result.policy.canonicalDigestPart());
        }
        sb.append('(');
        for (int i = 0; i < insn.operands.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(insn.operands.get(i).id);
        }
        sb.append(')');
        if (insn.intArg != 0) sb.append("#i=").append(insn.intArg);
        if (insn.longArg != 0L) sb.append("#l=").append(insn.longArg);
        if (insn.hasRawUtf8()) {
            byte[] utf = insn.rawUtf8Copy();
            sb.append("#u=").append(utf.length).append(':').append(HexFormat.of().formatHex(utf));
        }
        if (insn.owner != null) sb.append("#o=").append(insn.owner);
        if (insn.name != null) sb.append("#n=").append(insn.name);
        if (insn.desc != null) sb.append("#d=").append(insn.desc);
        if (insn.isInterface) sb.append("#itf=1");
        if (insn.cond != null) sb.append("#c=").append(insn.cond);
        if (insn.hasTargets()) {
            sb.append("#t=");
            for (int i = 0; i < insn.targetCount(); i++) sb.append(insn.targetAt(i)).append(',');
        }
        if (insn.hasSwitchKeys()) {
            sb.append("#k=");
            for (int i = 0; i < insn.switchKeyCount(); i++) sb.append(insn.switchKeyAt(i)).append(',');
        }
        if (insn.hasPhiPredBlocks()) {
            sb.append("#pp=");
            for (int i = 0; i < insn.phiPredCount(); i++) sb.append(insn.phiPredAt(i)).append(',');
        }
        if (!insn.effects.isEmpty()) {
            sb.append("#ef=");
            for (Effect ef : insn.effects) sb.append(ef.name()).append(',');
        }
        if (insn.exceptionSite != null) {
            sb.append("#es@").append(insn.exceptionSite.sourcePc).append('[');
            for (ExceptionSite.HandlerEdge he : insn.exceptionSite.handlers) {
                sb.append(he.catchType == null ? "*" : he.catchType).append("->b").append(he.handlerBlockId)
                  .append('@').append(he.startPc).append('-').append(he.endPc).append(':').append(he.handlerPc).append(';');
            }
            sb.append(']');
        }
        sb.append("#p=").append(insn.policy.canonicalDigestPart());
        update(md, sb.toString());
    }

    private static void update(MessageDigest md, String s) {
        md.update(s.getBytes(StandardCharsets.UTF_8));
    }
}
