package net.allenpixel.core.classfile.attribute;

import net.allenpixel.core.classfile.constpool.UsedConstantsCollector;
import net.allenpixel.core.classfile.hierarchy.ClassResolver;
import net.allenpixel.core.config.IgnoreMissingReferencesSpec;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;

import java.io.IOException;
import java.util.Set;

public interface ReferencingAttribute {
    void resolveReferences(ClassResolver classResolver1, IgnoreMissingReferencesSpec ignoreMissingReferencesSpec1, ScriptEnvironment scriptEnvironment1) throws FacetException, IOException;

    void applyMethodRenames();

    void collectReferencedClasses(Set set1);

    void applyFieldRenames();

    void collectReferencedMembers(Set set1, Set set2, Set set3, Set set4);

    void collectUsedConstants(char ba, int bb, UsedConstantsCollector usedConstantsCollector, char bc);

    String getOwnerName();

    boolean trimAnnotations(Object object, Object object1, Object object2);
}
