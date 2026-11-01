package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.TypeTextHolder;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class LiraScriptASTExtendsClause extends LiraScriptSimpleNode implements TypeTextHolder {
    public String superclassName;

    public LiraScriptASTExtendsClause() {
        super(153);
    }

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        LiraScriptNode liraScriptNode = (LiraScriptNode) object;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).execute(this, scriptEnvironment1);
        }

        ASTRenameFilterParameter aSTRenameFilterParameter = (ASTRenameFilterParameter) liraScriptNode;
        if (this.superclassName != null) {
            aSTRenameFilterParameter.setExtendsClassName(this.superclassName);
        }

        if (ba > 1) {
            for (int i = 0; i < ba; i++) {
                LiraScriptNode liraScriptNode1 = this.jjtGetChild(i);
                if (liraScriptNode1 instanceof ASTComplexAnnotationSpecifier) {
                    aSTRenameFilterParameter.setExtendsAnnotation((ASTComplexAnnotationSpecifier) liraScriptNode1);
                }
            }
        }
    }

    @Override
    public void setTypeText(Object object) {
        this.superclassName = (String) object;
    }
}
