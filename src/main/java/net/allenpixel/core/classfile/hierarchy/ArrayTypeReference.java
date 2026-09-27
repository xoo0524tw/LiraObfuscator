package net.allenpixel.core.classfile.hierarchy;

import net.allenpixel.core.classfile.ClassFileBase;
import net.allenpixel.core.classfile.NamedTypeRef;
import net.allenpixel.core.config.IgnoreMissingReferencesSpec;
import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ArrayTypeReference implements NamedTypeRef {
    private static final String LOOKUP_REASON = "looking for array type";
    public final String arrayDescriptor;
    public final int dimensions;
    public ClassFileBase elementClass;

    @Override
    public String getClassName() {
        return this.elementClass == null
                ? this.arrayDescriptor
                : ClassFileBase.toTypeDescriptor(this.elementClass.getClassName(), this.dimensions).replace('/', '.');
    }

    public ArrayTypeReference(String string, Integer integer, ClassResolver classResolver1, IgnoreMissingReferencesSpec ignoreMissingReferencesSpec1) throws FacetException, IOException {
        this.arrayDescriptor = string;
        this.dimensions = string.lastIndexOf("[") + 1;
        String string1 = ClassFileBase.extractClassName(this.arrayDescriptor);
        if (string1 != null) {
            this.elementClass = classResolver1.getVersionedClass(string1, integer, LOOKUP_REASON, ignoreMissingReferencesSpec1);
        }
    }

    @Override
    public boolean isPrimitive() {
        return false;
    }
}
