package net.allenpixel.obfuscator.core.xml;

import net.allenpixel.obfuscator.core.classfile.ClassFileBase;
import net.allenpixel.obfuscator.core.classfile.ProgramClass;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.util.ObservableHolder;

import java.io.IOException;

public interface XmlClassReferenceHandler {
    void handleQualifiedClassTag(Object object, ProgramClass programClass1) throws LiraException, IOException;

    void handlePropertyAttribute(XmlElementNode xmlElementNode, ProgramClass programClass1, String string) throws LiraException, IOException;

    void handleConstantAttribute(Object object, ProgramClass programClass1, Object object1, ObservableHolder observableHolder) throws LiraException, IOException;

    void handleResourceLocation(Object object, Object object1) throws LiraException, IOException;

    void reportWarning(Object object, Object object1);

    void handleFactoryAttribute(Object object, ProgramClass programClass1, Object object1, ObservableHolder observableHolder) throws LiraException, IOException;

    boolean handleAnnotatedEventHandler(XmlElementNode xmlElementNode, Object object, String string, ObservableHolder observableHolder) throws LiraException, IOException;

    void handleSimpleClassTag(Object object, ProgramClass programClass1) throws LiraException, IOException;

    void handleStaticPropertyAttribute(XmlElementNode xmlElementNode, ProgramClass programClass1, String string, Object object, String string1) throws LiraException, IOException;

    boolean handleControllerFieldId(
            XmlElementNode xmlElementNode, ProgramClass programClass1, ClassFileBase classFileBase, Object object, String string, ObservableHolder observableHolder
    ) throws LiraException, IOException;

    void handleControllerAttribute(Object object, Object object1, Object object2, Object object3) throws LiraException, IOException;

    boolean handleAnnotatedFieldId(XmlElementNode xmlElementNode, ClassFileBase classFileBase, Object object, String string, ObservableHolder observableHolder) throws LiraException, IOException;

    void handlePropertyTag(XmlElementNode xmlElementNode, ProgramClass programClass1) throws LiraException, IOException;

    void handleStaticPropertyTag(XmlElementNode xmlElementNode, ProgramClass programClass1, Object object, String string) throws LiraException, IOException;

    void handleResolvedClassElement(Object object, Object object1);

    boolean handleControllerEventHandler(
            XmlElementNode xmlElementNode, ProgramClass programClass1, Object object, String string, ObservableHolder observableHolder
    ) throws LiraException, IOException;
}
