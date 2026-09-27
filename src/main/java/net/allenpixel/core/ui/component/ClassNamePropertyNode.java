package net.allenpixel.core.ui.component;

import net.allenpixel.core.classfile.ClassFileComponent;

public class ClassNamePropertyNode extends ClassPropertyNode {
    public ClassNamePropertyNode(ClassFileComponent classFileComponent) {
        super("name", classFileComponent);
    }
}
