package net.allenpixel.core.classfile.attribute;

import net.allenpixel.core.util.FacetUtils;

import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;

public class SignatureTypeReferences {
    public final HashSet annotationClasses = FacetUtils.createHashSet(13);
    public final HashSet referencedClasses = FacetUtils.createHashSet(13);
    public final HashSet referencedFields = FacetUtils.createHashSet(13);
    public final HashSet referencedMethods = FacetUtils.createHashSet(13);

    public HashSet getAnnotationClasses() {
        return this.annotationClasses;
    }

    public HashSet getReferencedMethods() {
        return this.referencedMethods;
    }

    public HashSet getReferencedClasses() {
        return this.referencedClasses;
    }

    public HashSet getReferencedFields() {
        return this.referencedFields;
    }

    public Enumeration enumerateReferencedFields() {
        return Collections.enumeration(this.referencedFields);
    }

    public Enumeration enumerateAnnotationClasses() {
        return Collections.enumeration(this.annotationClasses);
    }

    public Enumeration enumerateReferencedMethods() {
        return Collections.enumeration(this.referencedMethods);
    }

    public Enumeration enumerateReferencedClasses() {
        return Collections.enumeration(this.referencedClasses);
    }
}
