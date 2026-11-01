package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.ScriptStatementInfo;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;
import java.util.Enumeration;
import java.util.Vector;

public class ASTGrouping extends LiraScriptSimpleNode implements ScriptStatementInfo {
    public Vector filterParameters = new Vector();

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        LiraScriptNode liraScriptNode = (LiraScriptNode) object;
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
