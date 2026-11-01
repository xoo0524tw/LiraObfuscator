package net.allenpixel.obfuscator.core.script.parser;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.parser.ast.SummarizingStatementNode;

import java.io.IOException;

public interface LiraScriptNode {
    int jjtGetNumChildren();

    void jjtOpen();

    void jjtClose();

    LiraScriptNode jjtGetChild(int ba);

    void jjtAddChild(LiraScriptNode liraScriptNode, int ba);

    LiraScriptNode jjtGetParent();

    SummarizingStatementNode getSummarizingStatement();

    void jjtSetParent(LiraScriptNode liraScriptNode);

    void execute(Object object, Object object1) throws LiraException, IOException;
}
