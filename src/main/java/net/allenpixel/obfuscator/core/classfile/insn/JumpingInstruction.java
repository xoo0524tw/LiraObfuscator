package net.allenpixel.obfuscator.core.classfile.insn;

import net.allenpixel.obfuscator.core.util.ListMultimap;

import java.util.List;
import java.util.Map;

public interface JumpingInstruction extends LabelTargetHolder {
    void addSuccessorBlocks(Map map1, ListMultimap listMultimap, List list1);
}
