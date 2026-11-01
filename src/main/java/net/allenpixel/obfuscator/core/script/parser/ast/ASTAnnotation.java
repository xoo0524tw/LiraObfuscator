package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.obfuscator.exclude.AnnotationMatcher;
import net.allenpixel.obfuscator.core.obfuscator.exclude.QualifiedNameMatcher;
import net.allenpixel.obfuscator.core.script.ScriptEnvironment;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptNode;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;
import net.allenpixel.obfuscator.core.util.LiraStringUtils;

import java.io.IOException;
import java.util.Iterator;
import java.util.Set;

public class ASTAnnotation extends LiraScriptSimpleNode implements AnnotationMatcher {
    public String internalNamePattern;
    public String namePattern;

    public ASTAnnotation() {
        super(181);
    }

    @Override
    public String getSpecText() {
        return "@" + this.namePattern;
    }

    @Override
    public void execute(Object object1, Object object) throws LiraException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        StringBuilder stringBuilder = new StringBuilder();
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            LiraScriptNode liraScriptNode = this.jjtGetChild(i);
            liraScriptNode.execute(this, scriptEnvironment1);
            QualifiedNameMatcher qualifiedNameMatcher = (QualifiedNameMatcher) liraScriptNode;
            stringBuilder.append(qualifiedNameMatcher.getSpecText());
        }

        this.namePattern = stringBuilder.toString();
        this.internalNamePattern = this.namePattern.replace('.', '/');
    }

    public boolean isLiteralName() {
        return this.internalNamePattern.indexOf("*") == -1;
    }

    @Override
    public boolean matchesAnyAnnotation(Set set1) {
        Iterator iterator = set1.iterator();

        while (iterator.hasNext()) {
            if (LiraStringUtils.matchesWildcard((String) iterator.next(), this.internalNamePattern)) {
                return true;
            }
        }

        return false;
    }
}
