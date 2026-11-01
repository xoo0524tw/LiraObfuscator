package net.allenpixel.obfuscator.core.proguard.config.parser;

import net.allenpixel.obfuscator.core.exceptions.LiraException;

import java.io.IOException;

public interface ProGuardConfigNode {
    void jjtSetParent(ProGuardConfigNode proGuardConfigNode);

    void jjtClose();

    void jjtOpen();

    void translate(Object object, Object object1) throws LiraException, IOException;

    ProGuardConfigNode jjtGetChild(int ba);

    ProGuardConfigNode jjtGetParent();

    void jjtAddChild(ProGuardConfigNode proGuardConfigNode, int ba);

    int jjtGetNumChildren();
}
