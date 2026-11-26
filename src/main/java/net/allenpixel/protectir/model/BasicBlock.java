package net.allenpixel.protectir.model;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** SSA basic block with ordered PHI nodes, linear body instructions, and one terminator. */
public final class BasicBlock {
    public final int id;
    public final int entryPc;
    public final boolean isHandler;
    public final Value exceptionValue; // non-null only if isHandler is true
    public final List<Instruction> phis;
    public final List<Instruction> instructions;
    public final Instruction terminator;
    public final List<Integer> normalSuccessors;
    public final List<Integer> exceptionalSuccessors;

    public BasicBlock(int id, int entryPc, boolean isHandler, Value exceptionValue,
                      List<Instruction> phis, List<Instruction> instructions, Instruction terminator,
                      List<Integer> normalSuccessors, List<Integer> exceptionalSuccessors) {
        this.id = id;
        this.entryPc = entryPc;
        this.isHandler = isHandler;
        this.exceptionValue = exceptionValue;
        this.phis = Collections.unmodifiableList(List.copyOf(Objects.requireNonNull(phis, "phis")));
        this.instructions = Collections.unmodifiableList(List.copyOf(Objects.requireNonNull(instructions, "instructions")));
        this.terminator = Objects.requireNonNull(terminator, "terminator");
        this.normalSuccessors = Collections.unmodifiableList(List.copyOf(Objects.requireNonNull(normalSuccessors, "normalSuccessors")));
        this.exceptionalSuccessors = Collections.unmodifiableList(List.copyOf(Objects.requireNonNull(exceptionalSuccessors, "exceptionalSuccessors")));
    }
}
