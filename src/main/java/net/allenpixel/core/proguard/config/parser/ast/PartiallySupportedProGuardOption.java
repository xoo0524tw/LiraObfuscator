package net.allenpixel.core.proguard.config.parser.ast;

import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public abstract class PartiallySupportedProGuardOption extends ProGuardConfigOptionBase {
    @Override
    public final void translateOption(Object object) throws FacetException, IOException {
    }

    @Override
    public final void translate(Object object1, Object object) throws FacetException, IOException {
        ((ProGuardConfigTranslator) object).logWarning("ProGuard '" + this.getOptionName() + "' command is not directly supported.");
    }

    public PartiallySupportedProGuardOption(int ba) {
        super(ba);
    }
}
