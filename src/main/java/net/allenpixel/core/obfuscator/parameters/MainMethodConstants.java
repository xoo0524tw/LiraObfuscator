package net.allenpixel.core.obfuscator.parameters;

import net.allenpixel.core.classfile.MethodSignature;

public interface MainMethodConstants {
    MethodSignature MAIN_METHOD_SIGNATURE = new MethodSignature("main([Ljava/lang/String;)V");
}
