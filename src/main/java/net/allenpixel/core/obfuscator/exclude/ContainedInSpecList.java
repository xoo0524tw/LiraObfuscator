package net.allenpixel.core.obfuscator.exclude;

import net.allenpixel.core.classfile.hierarchy.ClassRepository;
import net.allenpixel.core.script.ScriptEnvironment;

import java.util.List;

public abstract class ContainedInSpecList extends MemberExclusionSetsBase {
    public List unexclusionStatements;

    public ContainedInSpecList(ClassRepository classRepository1, List list1, List list2, ScriptEnvironment scriptEnvironment1) {
        super(classRepository1, list1, scriptEnvironment1);
        this.unexclusionStatements = list2;
    }
}
