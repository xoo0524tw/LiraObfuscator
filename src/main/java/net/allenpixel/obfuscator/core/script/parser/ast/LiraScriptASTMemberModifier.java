package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class LiraScriptASTMemberModifier extends LiraScriptSimpleNode {
    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        ASTMemberModifierHelper aSTMemberModifierHelper = (ASTMemberModifierHelper) this.jjtGetChild(0);
        aSTMemberModifierHelper.execute(this, scriptEnvironment1);
        String string = aSTMemberModifierHelper.getValue();
        ((ASTRenameFilterParameter) object).addMemberModifier(string);
    }

    public LiraScriptASTMemberModifier() {
        super(142);
    }
}
