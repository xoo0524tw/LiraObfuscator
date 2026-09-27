package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTLinkPackageName extends FacetScriptSimpleNode {
    public ASTLinkPackageName() {
        super(193);
    }

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ASTRenameFilterParameter aSTRenameFilterParameter = (ASTRenameFilterParameter) object;
        int ba = this.jjtGetNumChildren();
        StringBuffer stringBuffer = new StringBuffer();

        for (int i = 0; i < ba; i++) {
            stringBuffer.append(((ScriptValueNode) this.jjtGetChild(i)).getValue());
            if (i < ba - 1) {
                stringBuffer.append("/");
            }
        }

        aSTRenameFilterParameter.addLinkPackageName(stringBuffer.toString());
    }
}
