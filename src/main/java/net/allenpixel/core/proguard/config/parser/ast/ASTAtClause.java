package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardClassNameClause;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;
import net.allenpixel.core.proguard.ProGuardNameReceiver;
import net.allenpixel.core.proguard.config.parser.ProGuardConfigSimpleNode;

import java.io.IOException;

public class ASTAtClause extends ProGuardConfigSimpleNode implements ProGuardNameReceiver {
    public String annotationName;

    @Override
    public final void translate(Object object1, Object object) throws FacetException, IOException {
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
