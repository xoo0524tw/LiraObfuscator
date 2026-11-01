package net.allenpixel.obfuscator.core.classfile.hierarchy;

import net.allenpixel.obfuscator.core.classfile.FieldInfo;
import net.allenpixel.obfuscator.core.classfile.FieldNameTypeSignature;
import net.allenpixel.obfuscator.core.classfile.FieldSignature;
import net.allenpixel.obfuscator.core.classfile.MethodInfo;
import net.allenpixel.obfuscator.core.classfile.MethodSignature;
import net.allenpixel.obfuscator.core.classfile.ProgramClass;

import java.util.Enumeration;
import java.util.List;

public interface ClassMemberLookup extends ClassHierarchyQuery {
    List getNewFieldNames();

    boolean containsField(FieldSignature fieldSignature, ProgramClass programClass1);

    Enumeration enumerateProgramClasses();

    FieldInfo findField(String string, String string1, String string2);

    MethodInfo[] findMatchingMethods(ProgramClass programClass1, FieldNameTypeSignature fieldNameTypeSignature);

    void registerField(ProgramClass programClass1, FieldInfo fieldInfo);

    void registerMethod(MethodInfo methodInfo1, ProgramClass programClass1);

    Enumeration enumerateFieldsNamed(String string);

    Enumeration enumerateMethodSignaturesNamed(String string);

    Enumeration enumerateClassesDeclaringMethod(MethodSignature methodSignature1);

    boolean declaresMethod(MethodSignature methodSignature1, ProgramClass programClass1);

    boolean hasFieldNamed(String string, String string1);

    List getNewMethodNames();

    FieldInfo[] findFieldsByName(String string, String string1);

    FieldInfo findDeclaredField(Object object, Object object1);

    FieldInfo[] findFieldsBySignature(Object object);

    MethodInfo findDeclaredMethod(Object object, Object object1);
}
