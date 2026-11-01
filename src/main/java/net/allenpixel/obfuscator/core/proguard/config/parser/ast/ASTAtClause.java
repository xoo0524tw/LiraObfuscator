package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardClassNameClause;
import net.allenpixel.obfuscator.core.proguard.ProGuardConfigTranslator;
import net.allenpixel.obfuscator.core.proguard.ProGuardNameReceiver;
import net.allenpixel.obfuscator.core.proguard.config.parser.ProGuardConfigSimpleNode;

import java.io.IOException;

public class ASTAtClause extends ProGuardConfigSimpleNode implements ProGuardNameReceiver {
    public String annotationName;

    @Override
    public final void translate(Object object1, Object object) throws LiraException, IOException {
        ProGuardConfigTranslator proGuardConfigTranslator = (ProGuardConfigTranslator) object;
        ((ASTStarClause2) this.jjtGetChild(0)).translate(this, proGuardConfigTranslator);
        ((ProGuardClassNameClause) this.jjtGetParent()).setAnnotationName(this.annotationName);
    }

    public ASTAtClause() {
        super(80);
    }

    @Override
    public void setName(String string) {
        this.annotationName = string;
    }
}
