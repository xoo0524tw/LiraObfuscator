package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.proguard.ProGuardConfigTranslator;

import java.io.IOException;

public abstract class PartiallySupportedProGuardOption extends ProGuardConfigOptionBase {
    @Override
    public final void translateOption(Object object) throws LiraException, IOException {
    }

    @Override
    public final void translate(Object object1, Object object) throws LiraException, IOException {
        ((ProGuardConfigTranslator) object).logWarning("ProGuard '" + this.getOptionName() + "' command is not directly supported.");
    }

    public PartiallySupportedProGuardOption(int ba) {
        super(ba);
    }
}
