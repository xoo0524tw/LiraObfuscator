package net.allenpixel.obfuscator.core.classfile.attribute;

import net.allenpixel.obfuscator.core.classfile.ClassFileBase;
import net.allenpixel.obfuscator.core.classfile.ClassFileComponent;
import net.allenpixel.obfuscator.core.classfile.ClassFileInputStream;
import net.allenpixel.obfuscator.core.classfile.MethodInfo;
import net.allenpixel.obfuscator.core.classfile.ProgramClass;
import net.allenpixel.obfuscator.core.config.ObfuscateOptions;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.util.ListMultimap;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;

public class RuntimeInvisibleAnnotationsAttribute extends AnnotationsAttribute {
    public RuntimeInvisibleAnnotationsAttribute(
            ClassFileComponent classFileComponent,
            int ba,
            String string,
            ClassFileInputStream classFileInputStream,
            ListMultimap listMultimap,
            PrintWriter printWriter
    ) throws IOException {
        super(classFileComponent, ba, string, classFileInputStream, listMultimap, printWriter, "RuntimeInvisibleAnnotations");
        if (super.valid && this.getOwningClass().isProgramClass()) {
            AnnotationEntry annotationEntry = this.findAnnotation("net/allenpixel/obfuscator/annotation/LiraClassLevel", true);
            if (annotationEntry == null) {
                AnnotationEntry annotationEntry1 = this.findAnnotation("net/allenpixel/obfuscator/annotation/LiraMethodLevel", true);
                if (annotationEntry1 != null) {
                    MethodInfo methodInfo1 = (MethodInfo) this.getParent();
                    this.applyMethodLevelAnnotation(methodInfo1, annotationEntry1, printWriter);
                }
            } else {
                ProgramClass programClass1 = (ProgramClass) this.getParent();
                this.applyClassLevelAnnotation(programClass1, annotationEntry, printWriter);
            }
        }
    }

    public void readSpecificationValues(AnnotationEntry annotationEntry, AnnotationValueMap annotationValueMap, PrintWriter printWriter) {
        for (AnnotationElementPair annotationElementPair : annotationEntry.elements) {
            String string = annotationElementPair.getElementName();
            AnnotationElementValue annotationElementValue = annotationElementPair.getValue();
            if (annotationElementValue.getTag() == 101) {
                EnumElementValue enumElementValue = (EnumElementValue) annotationElementValue;
                enumElementValue.getEnumTypeName();
                String string1 = enumElementValue.getEnumConstantName();
                annotationValueMap.putValue(string, ObfuscateOptions.getLevelNameForPolicy(string1));
            } else {
                printWriter.println(
                        "ERROR: "
                                + this.getLocationName()
                                + " : "
                                + " Invalid tag '"
                                + (char) annotationElementValue.getTag()
                                + "' in '"
                                + "net/allenpixel/obfuscator/annotation/LiraClassLevel"
                                + "'"
                );
            }
        }
    }

    public AnnotationValueMap applyClassLevelAnnotation(ProgramClass programClass1, AnnotationEntry annotationEntry, PrintWriter printWriter) {
        AnnotationValueMap annotationValueMap = null;
        if (annotationEntry.elements.length > 0) {
            annotationValueMap = new AnnotationValueMap(this);
            this.readSpecificationValues(annotationEntry, annotationValueMap, printWriter);
            programClass1.setLiraAnnotationValues(annotationValueMap);
        }

        return annotationValueMap;
    }

    public AnnotationValueMap applyMethodLevelAnnotation(MethodInfo methodInfo1, AnnotationEntry annotationEntry, PrintWriter printWriter) {
        AnnotationValueMap annotationValueMap = null;
        if (annotationEntry.elements.length > 0) {
            annotationValueMap = new AnnotationValueMap(this);
            this.readSpecificationValues(annotationEntry, annotationValueMap, printWriter);
            methodInfo1.setLiraAnnotationValues(annotationValueMap);
        }

        return annotationValueMap;
    }

    public void removeAnnotationsOfType(String string, ScriptEnvironment scriptEnvironment1) {
        ArrayList arrayList = new ArrayList(super.annotations.length);

        for (AnnotationEntry annotationEntry : super.annotations) {
            if (annotationEntry.getTypeName().equals(string)) {
                if (scriptEnvironment1 != null && scriptEnvironment1.isVerbose()) {
                    ClassFileComponent classFileComponent = this.getParent();
                    scriptEnvironment1.getLogWriter()
                            .println(
                                    "Removing the processing specification annotation '"
                                            + ClassFileBase.toDottedName(string)
                                            + "' from "
                                            + (
                                            classFileComponent.isClassFile()
                                                    ? " class '" + ((ProgramClass) classFileComponent).getLocationName() + "'"
                                                    : " method '"
                                                    + ((MethodInfo) classFileComponent).toOriginalDisplayString()
                                                    + "' in class '"
                                                    + ((ProgramClass) classFileComponent.getParent()).getLocationName()
                                                    + "'"
                                    )
                            );
                }
            } else {
                arrayList.add(annotationEntry);
            }
        }

        super.annotations = ((net.allenpixel.obfuscator.core.classfile.attribute.AnnotationEntry[]) (arrayList.toArray(new AnnotationEntry[arrayList.size()])));
    }

    static {
        try {
            staticInit();
        } catch (Exception exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static void staticInit() {
    }
}
