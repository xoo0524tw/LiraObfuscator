package net.allenpixel.core.script.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.obfuscator.exclude.MemberSpecifierHandler;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.TypeTextHolder;
import net.allenpixel.core.script.parser.FacetScriptSimpleNode;

import java.io.IOException;

public class ASTFieldSignature extends FacetScriptSimpleNode implements TypeTextHolder {
    public String fieldType;
    public ASTComplexFieldSpecifier fieldSpecifier;

    public ASTFieldSignature() {
        super(200);
    }

    @Override
    public void execute(Object object, Object object1) throws FacetException, IOException {
        ScriptEnvironment scriptEnvironment1 = (ScriptEnvironment) object1;
        MemberSpecifierHandler memberSpecifierHandler = (MemberSpecifierHandler) object;
        int ba = this.jjtGetNumChildren();

        for (int i = 0; i < ba; i++) {
            this.jjtGetChild(i).execute(this, scriptEnvironment1);
        }

        if (this.fieldSpecifier != null) {
            memberSpecifierHandler.setFieldSpecifier(this.fieldSpecifier);
        }

        if (this.fieldType != null) {
            memberSpecifierHandler.setFieldType(this.fieldType);
        }
    }

    public void setFieldSpecifier(ASTComplexFieldSpecifier aSTComplexFieldSpecifier) {
        this.fieldSpecifier = aSTComplexFieldSpecifier;
    }

    @Override
    public void setTypeText(Object object) {
        this.fieldType = (String) object;
    }
}
