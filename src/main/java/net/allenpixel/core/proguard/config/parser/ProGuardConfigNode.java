package net.allenpixel.core.proguard.config.parser;

import net.allenpixel.core.exceptions.FacetException;

import java.io.IOException;

public interface ProGuardConfigNode {
    void jjtSetParent(ProGuardConfigNode proGuardConfigNode);

    void jjtClose();

    void jjtOpen();

    void translate(Object object, Object object1) throws FacetException, IOException;

    ProGuardConfigNode jjtGetChild(int ba);

    ProGuardConfigNode jjtGetParent();

    void jjtAddChild(ProGuardConfigNode proGuardConfigNode, int ba);

    int jjtGetNumChildren();
}
