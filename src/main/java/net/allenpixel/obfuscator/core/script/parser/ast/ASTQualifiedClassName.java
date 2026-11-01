package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.obfuscator.exclude.QualifiedNameMatcher;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.TypeTextHolder;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;

public class ASTQualifiedClassName extends LiraScriptSimpleNode {
    public StringBuilder nameBuilder = new StringBuilder();

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        LiraScriptNode liraScriptNode = (LiraScriptNode) object;
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            LiraScriptNode liraScriptNode1 = this.jjtGetChild(i);
            liraScriptNode1.execute(this, scriptEnvironment1);
            QualifiedNameMatcher qualifiedNameMatcher = (QualifiedNameMatcher) liraScriptNode1;
            this.nameBuilder.append(qualifiedNameMatcher.getSpecText());
        }

        TypeTextHolder typeTextHolder = (TypeTextHolder) liraScriptNode;
        typeTextHolder.setTypeText(this.getInternalName());
    }

    public String getInternalName() {
        return this.nameBuilder.toString().replace('.', '/');
    }

    public ASTQualifiedClassName() {
        super(217);
    }
}
