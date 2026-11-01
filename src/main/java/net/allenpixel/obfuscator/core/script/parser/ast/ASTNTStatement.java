package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;

import java.io.IOException;

public class ASTNTStatement extends ScriptStatementNode {
    public SummarizingStatementNode statement;

    @Override
    public void execute(Object object1, Object object) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        this.statement = (SummarizingStatementNode) this.jjtGetChild(0);
        this.statement.execute(this, scriptEnvironment1);
    }

    public ASTNTStatement() {
        super(1);
    }
}
