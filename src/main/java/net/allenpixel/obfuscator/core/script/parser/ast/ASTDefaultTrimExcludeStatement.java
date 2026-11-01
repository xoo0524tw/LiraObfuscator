package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public class ASTDefaultTrimExcludeStatement extends ParameterListStatement {
    private static final String STATEMENT_NAME = "default trim exclude";

    public ASTDefaultTrimExcludeStatement() {
        super(46);
    }

    @Override
    public void executeStatement(Object object, Object object1, Object object2, Object object3) throws LiraException, IOException {
    }

    @Override
    public String getStatementName() {
        return STATEMENT_NAME;
    }

    @Override
    public void printStartMessage(Object object) {
    }
}
