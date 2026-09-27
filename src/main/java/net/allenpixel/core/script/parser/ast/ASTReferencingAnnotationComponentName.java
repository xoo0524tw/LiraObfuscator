package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ASTReferencingAnnotationComponentName extends ScriptValueNode {
    public ASTReferencingAnnotationComponentName() {
        super(180);
    }

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ((ASTRenameFilterParameter) object).setReferencingAnnotationComponent(this.value);
    }
}
