package net.allenpixel.core.obfuscator.exclude;

import net.allenpixel.core.classfile.ProgramClass;
import net.allenpixel.core.classfile.hierarchy.ClassRepository;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;

import java.io.IOException;
import java.util.List;

public abstract class ExclusionHandlerBase extends ExclusionSetBase {
    public List unexclusionStatements;

    public abstract void unexcludeClass(ProgramClass programClass1, String string) throws FacetException, IOException;

    public ExclusionHandlerBase(ClassRepository classRepository1, List list1, List list2, ScriptEnvironment scriptEnvironment1) {
        super(classRepository1, list1, scriptEnvironment1);
        this.unexclusionStatements = list2;
    }
}
