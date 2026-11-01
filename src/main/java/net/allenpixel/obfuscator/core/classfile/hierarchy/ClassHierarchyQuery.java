package net.allenpixel.obfuscator.core.classfile.hierarchy;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.parser.ast.ASTComplexAnnotationSpecifier;

import java.io.IOException;
import java.util.Set;

public interface ClassHierarchyQuery {
    ClassResolver getClassResolver();

    boolean implementsInterfaceByOriginalName(String string, String string1) throws LiraException, IOException;

    boolean isHierarchySealed();

    String getOriginalClassName(Object object);

    boolean hasOriginalNameCaches();

    boolean isSubclassByOriginalName(String string, String string1) throws LiraException, IOException;

    Set getClassAnnotations(String string, Integer integer, boolean bl) throws LiraException, IOException;

    boolean extendsAnnotatedClass(String string, String string1, ASTComplexAnnotationSpecifier aSTComplexAnnotationSpecifier) throws LiraException, IOException;

    Set getClassAnnotations(Object object, String string, Integer integer, boolean bl) throws LiraException, IOException;

    boolean isSubclass(String string, String string1) throws LiraException, IOException;

    boolean isObjectMethodSignature(Object object);

    boolean implementsAnnotatedInterface(String string, String string1, ASTComplexAnnotationSpecifier aSTComplexAnnotationSpecifier) throws LiraException, IOException;

    boolean implementsAnnotatedInterfaceByOriginalName(String string, String string1, ASTComplexAnnotationSpecifier aSTComplexAnnotationSpecifier) throws LiraException, IOException;

    boolean implementsInterface(String string, String string1) throws LiraException, IOException;

    boolean extendsAnnotatedClassByOriginalName(String string, String string1, ASTComplexAnnotationSpecifier aSTComplexAnnotationSpecifier) throws LiraException, IOException;

    boolean isHierarchyMarked();
}
