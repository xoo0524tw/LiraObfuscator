package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class ASTLinkPackageName extends LiraScriptSimpleNode {
    public ASTLinkPackageName() {
        super(193);
    }

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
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
