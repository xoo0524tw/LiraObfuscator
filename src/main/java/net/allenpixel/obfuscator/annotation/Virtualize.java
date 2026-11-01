package net.allenpixel.obfuscator.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks a class (all eligible methods) or a single method for lira-vm virtualization.
 *  Read post-obfuscation by the lira-vm pass; a method-level {@code DoNotVirtualize}
 *  always wins over this annotation, and the exact whitelist wins over both. */
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface Virtualize {
}
