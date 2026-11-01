package net.allenpixel.obfuscator.core.ui.component;

import net.allenpixel.obfuscator.core.classfile.ClassFileComponent;

public class ClassNamePropertyNode extends ClassPropertyNode {
    public ClassNamePropertyNode(ClassFileComponent classFileComponent) {
        super("name", classFileComponent);
    }
}
