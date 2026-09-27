package net.allenpixel.core.classfile.hierarchy;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.parser.ast.ASTComplexAnnotationSpecifier;

import java.io.IOException;
import java.util.Set;

public interface ClassHierarchyQuery {
    ClassResolver getClassResolver();

    boolean implementsInterfaceByOriginalName(String string, String string1) throws FacetException, IOException;

    boolean isHierarchySealed();

    String getOriginalClassName(Object object);

    boolean hasOriginalNameCaches();

    boolean isSubclassByOriginalName(String string, String string1) throws FacetException, IOException;

    Set getClassAnnotations(String string, Integer integer, boolean bl) throws FacetException, IOException;

    boolean extendsAnnotatedClass(String string, String string1, ASTComplexAnnotationSpecifier aSTComplexAnnotationSpecifier) throws FacetException, IOException;

    Set getClassAnnotations(Object object, String string, Integer integer, boolean bl) throws FacetException, IOException;

    boolean isSubclass(String string, String string1) throws FacetException, IOException;

    boolean isObjectMethodSignature(Object object);

    boolean implementsAnnotatedInterface(String string, String string1, ASTComplexAnnotationSpecifier aSTComplexAnnotationSpecifier) throws FacetException, IOException;

    boolean implementsAnnotatedInterfaceByOriginalName(String string, String string1, ASTComplexAnnotationSpecifier aSTComplexAnnotationSpecifier) throws FacetException, IOException;

    boolean implementsInterface(String string, String string1) throws FacetException, IOException;

    boolean extendsAnnotatedClassByOriginalName(String string, String string1, ASTComplexAnnotationSpecifier aSTComplexAnnotationSpecifier) throws FacetException, IOException;

    boolean isHierarchyMarked();
}
