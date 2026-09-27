package net.allenpixel.core.xml;

import net.allenpixel.core.classfile.ClassFileBase;
import net.allenpixel.core.classfile.ProgramClass;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.util.ObservableHolder;

import java.io.IOException;

public interface XmlClassReferenceHandler {
    void handleQualifiedClassTag(Object object, ProgramClass programClass1) throws FacetException, IOException;

    void handlePropertyAttribute(XmlElementNode xmlElementNode, ProgramClass programClass1, String string) throws FacetException, IOException;

    void handleConstantAttribute(Object object, ProgramClass programClass1, Object object1, ObservableHolder observableHolder) throws FacetException, IOException;

    void handleResourceLocation(Object object, Object object1) throws FacetException, IOException;

    void reportWarning(Object object, Object object1);

    void handleFactoryAttribute(Object object, ProgramClass programClass1, Object object1, ObservableHolder observableHolder) throws FacetException, IOException;

    boolean handleAnnotatedEventHandler(XmlElementNode xmlElementNode, Object object, String string, ObservableHolder observableHolder) throws FacetException, IOException;

    void handleSimpleClassTag(Object object, ProgramClass programClass1) throws FacetException, IOException;

    void handleStaticPropertyAttribute(XmlElementNode xmlElementNode, ProgramClass programClass1, String string, Object object, String string1) throws FacetException, IOException;

    boolean handleControllerFieldId(
            XmlElementNode xmlElementNode, ProgramClass programClass1, ClassFileBase classFileBase, Object object, String string, ObservableHolder observableHolder
    ) throws FacetException, IOException;

    void handleControllerAttribute(Object object, Object object1, Object object2, Object object3) throws FacetException, IOException;

    boolean handleAnnotatedFieldId(XmlElementNode xmlElementNode, ClassFileBase classFileBase, Object object, String string, ObservableHolder observableHolder) throws FacetException, IOException;

    void handlePropertyTag(XmlElementNode xmlElementNode, ProgramClass programClass1) throws FacetException, IOException;

    void handleStaticPropertyTag(XmlElementNode xmlElementNode, ProgramClass programClass1, Object object, String string) throws FacetException, IOException;

    void handleResolvedClassElement(Object object, Object object1);

    boolean handleControllerEventHandler(
            XmlElementNode xmlElementNode, ProgramClass programClass1, Object object, String string, ObservableHolder observableHolder
    ) throws FacetException, IOException;
}
