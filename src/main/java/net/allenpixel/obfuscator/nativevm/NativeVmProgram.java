package net.allenpixel.obfuscator.nativevm;

import net.allenpixel.protectir.model.MethodIdentity;

/**
 * Compiled Tier 2 Native Register VM program for a single method.
 * Raw code words hold canonical opcodes at instruction boundaries;
 * {@link NativeVmSerializer} applies the per-build opcode permutation
 * and per-method rolling keystream encryption when packing FNJV.
 */
public final class NativeVmProgram {
    public static final class HandlerEntry {
        public final int startPc;
        public final int endPc;
        public final int handlerPc;
        public final int catchStrIdx; // -1 for catch-all
        public final int excReg;      // r[] index receiving Throwable

        public HandlerEntry(int startPc, int endPc, int handlerPc, int catchStrIdx, int excReg) {
            this.startPc = startPc;
            this.endPc = endPc;
            this.handlerPc = handlerPc;
            this.catchStrIdx = catchStrIdx;
            this.excReg = excReg;
        }
    }

    public final int defIdx;
    public final MethodIdentity identity;
    public final String irHash;
    public final int callerStrIdx;
    public final int retKind;
    public final int flags;
    public final int wCount;
    public final int rCount;
    public final int methodKey;
    public final int[] paramRegs;   // register index for each incoming arg (including 'this' if !static)
    public final int[] paramKinds;  // Descriptor kind for each param (including 9 for 'this' if !static)
    public final int[] rawCode;     // unencrypted words (canonical opcodes at opcodeWordOffsets)
    public final int[] opcodeWordOffsets;
    public final long[] const64;
    public final HandlerEntry[] handlers;
    public final int blockCount;
    public final int instructionCount;
    public final int fusedSuperinsns;

    public NativeVmProgram(int defIdx, MethodIdentity identity, String irHash, int callerStrIdx,
                           int retKind, int flags, int wCount, int rCount, int methodKey,
                           int[] paramRegs, int[] paramKinds, int[] rawCode, int[] opcodeWordOffsets,
                           long[] const64, HandlerEntry[] handlers,
                           int blockCount, int instructionCount, int fusedSuperinsns) {
        this.defIdx = defIdx;
        this.identity = identity;
        this.irHash = irHash;
        this.callerStrIdx = callerStrIdx;
        this.retKind = retKind;
        this.flags = flags;
        this.wCount = wCount;
        this.rCount = rCount;
        this.methodKey = methodKey;
        this.paramRegs = paramRegs;
        this.paramKinds = paramKinds;
        this.rawCode = rawCode;
        this.opcodeWordOffsets = opcodeWordOffsets;
        this.const64 = const64;
        this.handlers = handlers;
        this.blockCount = blockCount;
        this.instructionCount = instructionCount;
        this.fusedSuperinsns = fusedSuperinsns;
    }
}
