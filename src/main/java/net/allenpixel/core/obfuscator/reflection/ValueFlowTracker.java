package net.allenpixel.core.obfuscator.reflection;

import net.allenpixel.core.classfile.insn.BasicBlock;
import net.allenpixel.core.classfile.insn.MethodFlowAnalyzer;
import net.allenpixel.core.classfile.insn.ValueTraceFrame;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public interface ValueFlowTracker {
    void markVisited(int ba, int bb, int bc);

    boolean traceAtInstruction(ValueTraceFrame valueTraceFrame, int ba, BasicBlock basicBlock) throws FacetException, IOException;

    ValueFlowTracker getTrackerFrom(MethodFlowAnalyzer methodFlowAnalyzer);

    boolean isVisited(int ba, int bb, int bc);
}
