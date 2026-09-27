package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.obfuscator.exclude.QualifiedNameMatcher;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;
import net.allenpixel.core.util.FacetStringUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class ASTModuleName extends FacetScriptSimpleNode implements QualifiedNameMatcher {
    public String moduleName;
    public List nameComponents = new ArrayList();

    @Override
    public boolean matchesName(String string) {
        return FacetStringUtils.matchesWildcard(string, this.moduleName);
    }

    public ASTModuleName() {
        super(189);
    }

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        int ba = this.jjtGetNumChildren();
        StringBuilder stringBuilder = new StringBuilder();

        for (int i = 0; i < ba; i++) {
            String string = ((ScriptValueNode) this.jjtGetChild(i)).getValue();
            this.nameComponents.add(string);
            stringBuilder.append(string);
            if (i < ba - 1) {
                stringBuilder.append(".");
            }
        }

        this.moduleName = stringBuilder.toString();
    }

    public List getNameComponents() {
        int ba = this.jjtGetNumChildren();
        ArrayList arrayList = new ArrayList(ba);

        for (int i = 0; i < ba; i++) {
            ASTModuleNameComponent aSTModuleNameComponent = (ASTModuleNameComponent) this.jjtGetChild(i);
            arrayList.add(aSTModuleNameComponent.getValue());
        }

        return arrayList;
    }

    @Override
    public String getSpecText() {
        return this.moduleName + "/";
    }
}
