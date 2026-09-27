package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.ScriptStatementInfo;
import net.allenpixel.core.script.parser.FacetScriptNode;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;
import java.util.Enumeration;
import java.util.Vector;

public class ASTGrouping extends FacetScriptSimpleNode implements ScriptStatementInfo {
    public Vector filterParameters = new Vector();

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        FacetScriptNode facetScriptNode = (FacetScriptNode) object;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            ASTRenameFilterParameter aSTRenameFilterParameter = (ASTRenameFilterParameter) this.jjtGetChild(i);
            aSTRenameFilterParameter.execute(this, scriptEnvironment1);
            this.filterParameters.add(aSTRenameFilterParameter);
        }
    }

    public ASTGrouping() {
        super(42);
    }

    @Override
    public int getStatementLine() {
        return ((ASTGroupingsStatement) super.parent).getStatementLine();
    }

    @Override
    public String getStatementName() {
        return ((ASTGroupingsStatement) super.parent).getStatementName();
    }

    public Enumeration getFilterParameters() {
        return this.filterParameters.elements();
    }
}
