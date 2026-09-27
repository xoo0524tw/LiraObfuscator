package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.FacetScriptNode;

import java.io.IOException;
import java.util.List;

public abstract class ContainedInStatementBase extends ParameterListStatement {
    public ContainedInStatementBase(int ba) {
        super(ba);
    }

    @Override
    public void processParameters(int ba, ScriptEnvironment scriptEnvironment1) throws FacetException, IOException {
        ASTContainedInClause aSTContainedInClause = null;

        for (int i = 0; i < ba; i++) {
            FacetScriptNode facetScriptNode = this.jjtGetChild(i);
            if (facetScriptNode instanceof ASTContainedInClause) {
                aSTContainedInClause = (ASTContainedInClause) facetScriptNode;
            } else {
                ASTRenameFilterParameter aSTRenameFilterParameter = (ASTRenameFilterParameter) facetScriptNode;
                List list1;
                if (aSTContainedInClause != null) {
                    aSTRenameFilterParameter.setContainedInClause(aSTContainedInClause);
                    aSTContainedInClause = null;
                    list1 = super.parameters;
                } else {
                    list1 = super.parameters;
                }

                list1.add(aSTRenameFilterParameter);
            }

            facetScriptNode.execute(this, scriptEnvironment1);
        }
    }
}
