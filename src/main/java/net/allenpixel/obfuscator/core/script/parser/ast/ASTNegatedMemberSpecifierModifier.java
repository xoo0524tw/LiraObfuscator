package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;

import java.io.IOException;

public class ASTNegatedMemberSpecifierModifier extends ScriptValueNode {
    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        ASTMemberModifierHelper aSTMemberModifierHelper = (ASTMemberModifierHelper) this.jjtGetChild(0);
        aSTMemberModifierHelper.execute(this, scriptEnvironment1);
        String string = aSTMemberModifierHelper.getValue();
        ((ASTMemberSpecifier) object).addModifier("!" + string);
    }

    public ASTNegatedMemberSpecifierModifier() {
        super(145);
    }
}
