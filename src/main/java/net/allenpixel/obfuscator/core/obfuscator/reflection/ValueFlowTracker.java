package net.allenpixel.obfuscator.core.obfuscator.reflection;

import net.allenpixel.obfuscator.core.classfile.insn.BasicBlock;
import net.allenpixel.obfuscator.core.classfile.insn.MethodFlowAnalyzer;
import net.allenpixel.obfuscator.core.classfile.insn.ValueTraceFrame;
import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public interface ValueFlowTracker {
    void markVisited(int ba, int bb, int bc);

    boolean traceAtInstruction(ValueTraceFrame valueTraceFrame, int ba, BasicBlock basicBlock) throws LiraException, IOException;

    ValueFlowTracker getTrackerFrom(MethodFlowAnalyzer methodFlowAnalyzer);

    boolean isVisited(int ba, int bb, int bc);
}
