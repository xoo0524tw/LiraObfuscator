package net.allenpixel.obfuscator.core.classfile.attribute;

import net.allenpixel.obfuscator.core.classfile.constpool.UsedConstantsCollector;
import net.allenpixel.obfuscator.core.classfile.hierarchy.ClassResolver;
import net.allenpixel.obfuscator.core.config.IgnoreMissingReferencesSpec;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;

import java.io.IOException;
import java.util.Set;

public interface ReferencingAttribute {
    void resolveReferences(ClassResolver classResolver1, IgnoreMissingReferencesSpec ignoreMissingReferencesSpec1, ScriptEnvironment scriptEnvironment1) throws LiraException, IOException;

    void applyMethodRenames();

    void collectReferencedClasses(Set set1);

    void applyFieldRenames();

    void collectReferencedMembers(Set set1, Set set2, Set set3, Set set4);

    void collectUsedConstants(char ba, int bb, UsedConstantsCollector usedConstantsCollector, char bc);

    String getOwnerName();

    boolean trimAnnotations(Object object, Object object1, Object object2);
}
