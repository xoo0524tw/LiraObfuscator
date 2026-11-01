package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.TypeTextHolder;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class ASTClassInitializationOrder extends LiraScriptSimpleNode implements TypeTextHolder {
    public String precedingClassName;
    public String followingClassName;

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        LiraScriptNode liraScriptNode = (LiraScriptNode) object;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).execute(this, scriptEnvironment1);
        }

        ASTClassInitializationOrderStatement aSTClassInitializationOrderStatement = (ASTClassInitializationOrderStatement) liraScriptNode;
        aSTClassInitializationOrderStatement.addInitializationOrder(this.precedingClassName, this.followingClassName);
    }

    public ASTClassInitializationOrder() {
        super(84);
    }

    @Override
    public void setTypeText(Object object) {
        String string = (String) object;
        if (this.precedingClassName == null) {
            this.precedingClassName = string;
        } else {
            this.followingClassName = string;
        }
    }
}
