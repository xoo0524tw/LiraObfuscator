package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class ASTReferencingAnnotationComponentName extends ScriptValueNode {
    public ASTReferencingAnnotationComponentName() {
        super(180);
    }

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ((ASTRenameFilterParameter) object).setReferencingAnnotationComponent(this.value);
    }
}
