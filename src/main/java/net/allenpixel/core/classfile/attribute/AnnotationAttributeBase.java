package net.allenpixel.core.classfile.attribute;

import net.allenpixel.core.classfile.ClassFileBase;
import net.allenpixel.core.classfile.ClassFileComponent;
import net.allenpixel.core.classfile.ClassFileInputStream;
import net.allenpixel.core.classfile.MemberInfo;
import net.allenpixel.core.classfile.MethodInfo;
import net.allenpixel.core.util.ListMultimap;

import java.io.IOException;

public abstract class AnnotationAttributeBase extends ParsedAttributeBase implements ReferencingAttribute {
    @Override
    public String getOwnerName() {
        ClassFileComponent classFileComponent = this.getParent();
        if (classFileComponent instanceof ClassFileBase) {
            return ((ClassFileBase) classFileComponent).getLocationName();
        } else if (classFileComponent instanceof MemberInfo) {
            return ((MemberInfo) classFileComponent).toDisplayString();
        } else if (classFileComponent instanceof CodeAttributeBody) {
            return ((MethodInfo) ((CodeAttributeBody) classFileComponent).getParent()).toDisplayString();
        } else {
            return classFileComponent instanceof RecordComponent ? ((RecordAttribute) ((RecordComponent) classFileComponent).getParent()).getLocationName() : "";
        }
    }

    public AnnotationAttributeBase(
            ClassFileComponent classFileComponent, int ba, String string, ClassFileInputStream classFileInputStream, ListMultimap listMultimap
    ) throws IOException {
        super(classFileComponent, ba, string, classFileInputStream, listMultimap);
    }

    public boolean isClassLevel() {
        return this.getParent() instanceof ClassFileBase;
    }
}
