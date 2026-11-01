package net.allenpixel.obfuscator.core.classfile;

import net.allenpixel.obfuscator.core.archive.InputFileLocation;
import net.allenpixel.obfuscator.core.classfile.attribute.Attribute;
import net.allenpixel.obfuscator.core.classfile.attribute.ModuleAttribute;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.util.ListenerRegistry;
import net.allenpixel.obfuscator.core.util.ObservableHolder;
import net.allenpixel.obfuscator.core.util.ThreeKeyMultiMap;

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
    ) throws LiraException, IOException {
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
