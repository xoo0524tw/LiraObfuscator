package net.allenpixel.core.obfuscator.exclude;

import net.allenpixel.core.classfile.ClassFileBase;
import net.allenpixel.core.classfile.hierarchy.ClassHierarchyQuery;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public interface MemberSpecifierMatcher extends DescribableSpec {
    boolean hasMatchingMember(ClassFileBase classFileBase, ClassHierarchyQuery classHierarchyQuery) throws FacetException, IOException;
}
