package net.allenpixel.obfuscator.core.script.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.obfuscator.exclude.QualifiedNameMatcher;
import net.allenpixel.obfuscator.core.script.parser.LiraScriptSimpleNode;
import net.allenpixel.obfuscator.core.util.LiraStringUtils;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class ASTPackageName extends LiraScriptSimpleNode implements QualifiedNameMatcher {
    public String dottedName;
    private String internalName;
    public ArrayList nameComponents = new ArrayList();
    private final String subpackageWildcardSuffix = "/*";

    @Override
    public void execute(Object object, Object object1) throws LiraException, IOException {
        int ba = this.jjtGetNumChildren();
        StringBuilder stringBuilder = new StringBuilder();
        StringBuilder stringBuilder1 = new StringBuilder();

        for (int i = 0; i < ba; i++) {
            String string = ((ScriptValueNode) this.jjtGetChild(i)).getValue();
            this.nameComponents.add(string);
            stringBuilder.append(string);
            stringBuilder.append(".");
            stringBuilder1.append(string);
            if (i < ba - 1) {
                stringBuilder1.append("/");
            }
        }

        this.dottedName = stringBuilder.toString();
        this.internalName = stringBuilder1.toString();
    }

    public ASTPackageName() {
        super(191);
    }

    public boolean isLiteralName() {
        return this.dottedName.indexOf("*") == -1;
    }

    @Override
    public String getSpecText() {
        return this.dottedName;
    }

    @Override
    public boolean matchesName(String string) {
        boolean bl = LiraStringUtils.matchesWildcard(string, this.internalName);
        if (!bl && ((ASTComplexPackageSpecifier) super.parent).hasDotSuffix()) {
            String string1 = this.internalName + "/*";
            bl = LiraStringUtils.matchesWildcard(string, string1);
        }

        return bl;
    }

    public List getNameComponents() {
        return LiraUtils.copyArrayList(this.nameComponents);
    }
}
