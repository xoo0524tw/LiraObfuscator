package net.allenpixel.obfuscator.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Opts a method (or every method of a class) out of lira-vm virtualization even when
 *  the enclosing class carries {@code @Virtualize}. */
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface DoNotVirtualize {
}
