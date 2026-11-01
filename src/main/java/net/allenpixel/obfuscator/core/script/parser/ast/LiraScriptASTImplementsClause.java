package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.TypeTextHolder;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;
import java.util.ArrayList;

public class LiraScriptASTImplementsClause extends LiraScriptSimpleNode implements TypeTextHolder {
    public ArrayList interfaceNames = new ArrayList();

    @Override
    public void setTypeText(Object object) {
        this.interfaceNames.add(object);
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
        int bc = 0;
        int be = 0;

        for (ArrayList arrayList = this.interfaceNames; be < arrayList.size(); arrayList = this.interfaceNames) {
            aSTRenameFilterParameter.addImplementsName((String) this.interfaceNames.get(bc));
            be = ++bc;
        }

        boolean bl = false;

        for (int i = 0; i < ba; i++) {
            LiraScriptNode liraScriptNode1 = this.jjtGetChild(i);
            if (liraScriptNode1 instanceof ASTComplexAnnotationSpecifier) {
                aSTRenameFilterParameter.addImplementsAnnotation((ASTComplexAnnotationSpecifier) liraScriptNode1);
                bl = true;
            } else if (liraScriptNode1 instanceof ASTQualifiedClassName) {
                if (!bl) {
                    aSTRenameFilterParameter.addImplementsAnnotation(null);
                }

                bl = false;
            }
        }
    }

    public LiraScriptASTImplementsClause() {
        super(154);
    }
}
