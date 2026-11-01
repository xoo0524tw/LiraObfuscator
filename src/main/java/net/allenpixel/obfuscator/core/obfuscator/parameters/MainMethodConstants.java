package net.allenpixel.obfuscator.core.obfuscator.parameters;

import net.allenpixel.obfuscator.core.classfile.MethodSignature;

public interface MainMethodConstants {
    MethodSignature MAIN_METHOD_SIGNATURE = new MethodSignature("main([Ljava/lang/String;)V");
}
