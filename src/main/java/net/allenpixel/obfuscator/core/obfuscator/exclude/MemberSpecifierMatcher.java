package net.allenpixel.obfuscator.core.obfuscator.exclude;

import net.allenpixel.obfuscator.core.classfile.ClassFileBase;
import net.allenpixel.obfuscator.core.classfile.hierarchy.ClassHierarchyQuery;
import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public interface MemberSpecifierMatcher extends DescribableSpec {
    boolean hasMatchingMember(ClassFileBase classFileBase, ClassHierarchyQuery classHierarchyQuery) throws LiraException, IOException;
}
