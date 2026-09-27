package net.allenpixel.core.classfile.insn;

import net.allenpixel.core.util.ListMultimap;

import java.util.List;
import java.util.Map;

public interface JumpingInstruction extends LabelTargetHolder {
    void addSuccessorBlocks(Map map1, ListMultimap listMultimap, List list1);
}
