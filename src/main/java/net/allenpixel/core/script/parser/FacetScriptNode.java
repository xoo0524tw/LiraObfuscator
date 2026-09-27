package net.allenpixel.core.script.parser;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.parser.ast.SummarizingStatementNode;

import java.io.IOException;

public interface FacetScriptNode {
    int jjtGetNumChildren();

    void jjtOpen();

    void jjtClose();

    FacetScriptNode jjtGetChild(int ba);

    void jjtAddChild(FacetScriptNode facetScriptNode, int ba);

    FacetScriptNode jjtGetParent();

    SummarizingStatementNode getSummarizingStatement();

    void jjtSetParent(FacetScriptNode facetScriptNode);

    void execute(Object object, Object object1) throws FacetException, IOException;
}
