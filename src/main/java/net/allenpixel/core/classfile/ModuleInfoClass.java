package net.allenpixel.core.classfile;

import net.allenpixel.core.archive.InputFileLocation;
import net.allenpixel.core.classfile.attribute.Attribute;
import net.allenpixel.core.classfile.attribute.ModuleAttribute;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.util.ListenerRegistry;
import net.allenpixel.core.util.ObservableHolder;
import net.allenpixel.core.util.ThreeKeyMultiMap;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.HashMap;

public class ModuleInfoClass extends ProgramClass {
    public ModuleAttribute moduleAttribute;
    public String moduleName;
    private final String originalModuleName;

    public ModuleInfoClass(
            ClassFileInputStream classFileInputStream,
            InputFileLocation inputFileLocation,
            ObservableHolder observableHolder,
            ListenerRegistry listenerRegistry1,
            PrintWriter printWriter,
            ThreeKeyMultiMap threeKeyMultiMap
    ) throws FacetException, IOException {
        super(classFileInputStream, inputFileLocation, observableHolder, listenerRegistry1, printWriter, threeKeyMultiMap);

        for (Attribute attribute : this.attributes) {
            if (attribute instanceof ModuleAttribute) {
                this.moduleAttribute = (ModuleAttribute) attribute;
                break;
            }
        }

        this.moduleName = this.moduleAttribute.getModuleName();
        this.originalModuleName = this.moduleName;
    }

    public void applyPackageRenames(HashMap hashMap) {
        this.constantPool.applyPackageRenames(hashMap);
    }

    public String getModuleName() {
        return this.moduleName;
    }
}
