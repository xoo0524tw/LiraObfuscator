package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.obfuscator.exclude.AnnotationMatcher;
import net.allenpixel.core.obfuscator.exclude.QualifiedNameMatcher;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.FacetScriptNode;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;
import net.allenpixel.core.util.FacetStringUtils;

import java.io.IOException;
import java.util.Iterator;
import java.util.Set;

public class ASTAnnotation extends FacetScriptSimpleNode implements AnnotationMatcher {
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
    public void execute(Object object1, Object object) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object;
        StringBuilder stringBuilder = new StringBuilder();
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            FacetScriptNode facetScriptNode = this.jjtGetChild(i);
            facetScriptNode.execute(this, scriptEnvironment1);
            QualifiedNameMatcher qualifiedNameMatcher = (QualifiedNameMatcher) facetScriptNode;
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
            if (FacetStringUtils.matchesWildcard((String) iterator.next(), this.internalNamePattern)) {
                return true;
            }
        }

        return false;
    }
}
