package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class FacetScriptASTInput extends FacetScriptSimpleNode {
    public FacetScriptASTInput() {
        super(0);
    }

    public int countSaveStatements() {
        int ba = 0;
        int bb = this.jjtGetNumChildren();

        for (int i = 0; i < bb; i++) {
            if ((ScriptStatementNode) ((ASTNTStatement) this.jjtGetChild(i)).jjtGetChild(0) instanceof SaveStatementNode) {
                ba++;
            }
        }

        return ba;
    }

    public int countLoadStatements() {
        int ba = 0;
        int bb = this.jjtGetNumChildren();

        for (int i = 0; i < bb; i++) {
            if ((ScriptStatementNode) ((ASTNTStatement) this.jjtGetChild(i)).jjtGetChild(0) instanceof ASTLoadStatement) {
                ba++;
            }
        }

        return ba;
    }

    @Override
    public void execute(Object object1, Object object) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).execute(this, scriptEnvironment1);
        }
    }
}
