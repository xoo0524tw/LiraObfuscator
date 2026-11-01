package net.allenpixel.obfuscator.core.classfile.constpool;

import net.allenpixel.obfuscator.core.classfile.AbstractFieldInfo;
import net.allenpixel.obfuscator.core.classfile.ClassFileBase;
import net.allenpixel.obfuscator.core.classfile.FieldInfo;
import net.allenpixel.obfuscator.core.classfile.MethodSignature;
import net.allenpixel.obfuscator.core.classfile.ProgramClass;
import net.allenpixel.obfuscator.core.classfile.hierarchy.ClassHierarchyNode;
import net.allenpixel.obfuscator.core.classfile.hierarchy.ClassResolver;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

public class ResolvedConstantDynamic extends ResolvedDynamicRef {
    public static ConstantPoolTag TAG;
    public AbstractFieldInfo referencedField;

    static {
        try {
            staticInit();
        } catch (Exception exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    @Override
    public void collectReferencedProgramClasses(Set set1, Set set2, Set set3, Set set4) {
        super.collectReferencedProgramClasses(set1, set2, set3, set4);
        if (this.referencedField != null && this.referencedField.isProgramMember()) {
            set3.add((FieldInfo) this.referencedField);
            ClassFileBase classFileBase = this.referencedField.getOwningClass();
            if (this.referencedField.isStatic()) {
                set2.add((ProgramClass) classFileBase);
            } else {
                set1.add((ProgramClass) classFileBase);
            }
        }
    }

    @Override
    public ConstantPoolTag getTag() {
        return TAG;
    }

    public ResolvedConstantDynamic(int ba, AbstractConstantPool abstractConstantPool, int bb, ResolvedNameAndType resolvedNameAndType) {
        super(ba, abstractConstantPool, bb, resolvedNameAndType);
    }

    @Override
    public void collectReferencedClasses(Set set1, Set set2, Set set3, Set set4) {
        super.collectReferencedClasses(set1, set2, set3, set4);
        if (this.referencedField != null) {
            set3.add(this.referencedField);
            ClassFileBase classFileBase = this.referencedField.getOwningClass();
            if (!ClassHierarchyNode.isUnknownClass(classFileBase.getClassName())) {
                if (this.referencedField.isStatic()) {
                    set2.add((ProgramClass) classFileBase);
                } else {
                    set1.add(classFileBase);
                }
            }
        }
    }

    public void resolveTypeClass(ClassResolver classResolver1) throws LiraException, IOException {
        super.nameAndType.getName();
        String string = MethodSignature.getReturnPart(super.nameAndType.getDescriptor());
        if (string.charAt(0) != '[' && !ConstantPoolEntry.isPrimitiveDescriptor(string)) {
            String string1 = string.substring(1, string.length() - 1);
            ConstantPoolEntry[] constantPoolEntrys = this.bootstrapMethod.copyArguments();
            HashSet hashSet = LiraUtils.createHashSet();

            for (int i = 0; i < constantPoolEntrys.length; i++) {
                if (constantPoolEntrys[i] instanceof ResolvedMethodType) {
                    hashSet.add(((ResolvedMethodType) constantPoolEntrys[i]).getDescriptor());
                } else if (constantPoolEntrys[i] instanceof ResolvedMethodHandleConstant) {
                    hashSet.add(((ResolvedMethodHandleConstant) constantPoolEntrys[i]).getMemberRef().getDescriptor());
                }
            }

            ClassFileBase classFileBase = this.getOwnerClass();
            Integer integer = classFileBase.hasReleaseVersion() ? classFileBase.getReleaseVersion() : null;
            classResolver1.getVersionedClass(
                    string1, integer, "looking for class '" + LiraUtils.slashesToDots(string1) + "' which is referenced in class '" + this.getOwnerFilePath() + "'"
            );
        }
    }

    private static void staticInit() {
        TAG = ConstantPoolTag.CONSTANT_DYNAMIC;
    }
}
