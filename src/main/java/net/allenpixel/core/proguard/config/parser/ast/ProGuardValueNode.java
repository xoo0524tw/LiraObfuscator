package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;
import net.allenpixel.core.proguard.config.parser.ProGuardConfigNode;
import net.allenpixel.core.proguard.config.parser.ProGuardConfigSimpleNode;

import java.io.IOException;

public abstract class ProGuardValueNode extends ProGuardConfigSimpleNode {
    public String value;

    public final String getValue() {
        return this.value;
    }

    public ProGuardValueNode(int ba) {
        super(ba);
    }

    @Override
    public void translate(Object object, Object object1) throws FacetException, IOException {
        ProGuardConfigNode proGuardConfigNode = (ProGuardConfigNode) object;
        ProGuardConfigTranslator proGuardConfigTranslator = (ProGuardConfigTranslator) object1;
        super.translate(proGuardConfigNode, proGuardConfigTranslator);
    }

    public final void setValue(String string) {
        this.value = string.trim();
    }
}
