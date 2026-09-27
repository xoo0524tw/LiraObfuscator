package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ASTIntegerLiteral extends ScriptValueNode {
    public ASTIntegerLiteral() {
        super(219);
    }

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
    }
}
