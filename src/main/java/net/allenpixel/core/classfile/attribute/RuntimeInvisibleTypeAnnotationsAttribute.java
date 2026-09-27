package net.allenpixel.core.classfile.attribute;

import net.allenpixel.core.classfile.ClassFileComponent;
import net.allenpixel.core.classfile.ClassFileInputStream;
import net.allenpixel.core.util.ListMultimap;

import java.io.IOException;
import java.io.PrintWriter;

public class RuntimeInvisibleTypeAnnotationsAttribute extends TypeAnnotationsAttribute {
    private static final String ATTRIBUTE_NAME = "RuntimeInvisibleTypeAnnotations";

    public RuntimeInvisibleTypeAnnotationsAttribute(
            ClassFileComponent classFileComponent,
            int ba,
            String string,
            ClassFileInputStream classFileInputStream,
            ListMultimap listMultimap,
            ListMultimap listMultimap1,
            PrintWriter printWriter
    ) throws IOException {
        super(classFileComponent, ba, string, classFileInputStream, listMultimap, listMultimap1, printWriter, ATTRIBUTE_NAME);
    }
}
