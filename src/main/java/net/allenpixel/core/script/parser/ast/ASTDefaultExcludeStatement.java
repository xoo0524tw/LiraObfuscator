package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public class ASTDefaultExcludeStatement extends ParameterListStatement {
    private static final String STATEMENT_NAME = "default exclude";

    @Override
    public void executeStatement(Object object, Object object1, Object object2, Object object3) throws FacetException, IOException {
    }

    @Override
    public void printStartMessage(Object object) {
    }

    @Override
    public String getStatementName() {
        return STATEMENT_NAME;
    }

    public ASTDefaultExcludeStatement() {
        super(44);
    }
}
