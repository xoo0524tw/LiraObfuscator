package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.FacetScriptNode;
import net.allenpixel.core.util.FacetUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public abstract class LiteralParamStatementNode extends SummarizingStatementNode {
    public Map namedValues = FacetUtils.createHashMap();
    public List literalValues = new ArrayList();

    public LiteralParamStatementNode() {
        super(57);
    }

    @Override
    public final void execute(Object object1, Object object) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        int ba = this.jjtGetNumChildren();
        int messageCount = scriptEnvironment1.getMessageCount();
        int warningCount = scriptEnvironment1.getWarningCount();
        int errorCount = scriptEnvironment1.getErrorCount();

        for (int i = 0; i < ba; i++) {
            FacetScriptNode facetScriptNode = this.jjtGetChild(i);
            if (facetScriptNode instanceof FacetScriptASTStringLiteral) {
                FacetScriptASTStringLiteral facetScriptASTStringLiteral = (FacetScriptASTStringLiteral) facetScriptNode;
                String string = facetScriptASTStringLiteral.getValue();
                if (this.literalValues.contains(string)) {
                    scriptEnvironment1.logWarning(
                            "\""
                                    + string
                                    + "\" appears more than once in \""
                                    + this.getStatementName()
                                    + "\" statement at line "
                                    + this.getStatementLine()
                                    + ". First occurrence will be used."
                    );
                } else {
                    this.literalValues.add(string);
                }
            } else if (facetScriptNode instanceof SingleValueParameterNode) {
                SingleValueParameterNode singleValueParameterNode1 = (SingleValueParameterNode) facetScriptNode;
                FacetScriptNode facetScriptNode1 = singleValueParameterNode1.jjtGetChild(0);
                facetScriptNode1.execute(this, scriptEnvironment1);
                SingleValueParameterNode singleValueParameterNode = (SingleValueParameterNode) facetScriptNode1;
                String string1 = ((java.lang.String) (this.namedValues.put(singleValueParameterNode.getParameterName(), singleValueParameterNode.getValue(0))));
                if (string1 != null) {
                    scriptEnvironment1.logWarning(
                            "\""
                                    + singleValueParameterNode.getParameterName()
                                    + "\" appears more than once in \""
                                    + this.getStatementName()
                                    + "\" statement at line "
                                    + this.getStatementLine()
                                    + ".  First occurrence will be used."
                    );
                    this.namedValues.put(singleValueParameterNode.getParameterName(), string1);
                }
            } else {
                scriptEnvironment1.logFatalError(
                        this.getClass().getName() + " had " + facetScriptNode.getClass().getName() + " as child " + i + " at line " + this.getStatementLine() + "."
                );
            }
        }

        Integer integer1 = errorCount;
        Integer integer = warningCount;
        this.executeStatement(scriptEnvironment1, messageCount, integer, integer1);
    }
}
