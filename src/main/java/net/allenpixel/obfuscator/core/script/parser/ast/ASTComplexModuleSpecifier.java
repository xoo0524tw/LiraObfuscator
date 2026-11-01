package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.obfuscator.exclude.QualifiedNameMatcher;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;

import java.io.IOException;
import java.util.List;

public class ASTComplexModuleSpecifier extends NameMatchingSpecifierNode {
    public boolean excludesModuleName;

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        LiraScriptNode liraScriptNode = (LiraScriptNode) object;
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        this.jjtGetChild(0).execute(this, scriptEnvironment1);
        if (liraScriptNode instanceof ASTRenameFilterParameter) {
            ((ASTRenameFilterParameter) liraScriptNode).setModuleSpecifier(this);
        }
    }

    @Override
    public String getSpecText() {
        int flowControlKey = LiraScriptSimpleNode.getFlowControlKey();
        StringBuilder stringBuilder = new StringBuilder();
        String string = ((QualifiedNameMatcher) this.jjtGetChild(0)).getSpecText();
        if (flowControlKey != 0) {
            stringBuilder = stringBuilder.append(string);
            string = this.excludesModuleName ? "^" : "";
        }

        return stringBuilder.append(string).toString();
    }

    public void setExcludesModuleName() {
        this.excludesModuleName = true;
    }

    public double estimateMatchFraction() {
        double ba = 1.0;
        QualifiedNameMatcher qualifiedNameMatcher = (QualifiedNameMatcher) this.jjtGetChild(0);
        if (qualifiedNameMatcher instanceof ASTModuleName) {
            List list1 = ((ASTModuleName) qualifiedNameMatcher).getNameComponents();
            if (list1.size() > 0) {
                if (ASTRenameFilterParameter.isAnyWildcard((String) list1.get(list1.size() - 1))) {
                    if (list1.size() > 1) {
                        ba *= 0.25;
                    }
                } else {
                    ba *= 0.1;
                }
            }
        }

        return ba;
    }

    public ASTComplexModuleSpecifier() {
        super(182);
    }

    @Override
    public boolean isLiteralName() {
        QualifiedNameMatcher qualifiedNameMatcher = (QualifiedNameMatcher) this.jjtGetChild(0);
        return qualifiedNameMatcher instanceof NameMatchingSpecifierNode ? ((NameMatchingSpecifierNode) qualifiedNameMatcher).isLiteralName() : false;
    }
}
