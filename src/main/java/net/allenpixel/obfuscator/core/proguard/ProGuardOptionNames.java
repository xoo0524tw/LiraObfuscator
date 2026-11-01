package net.allenpixel.obfuscator.core.proguard;

import net.allenpixel.obfuscator.core.util.ArrayCollection;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.util.Set;

public interface ProGuardOptionNames {
    String[] FILE_ARG_OPTIONS = new String[]{
            "-adaptclassstrings",
            "-adaptresourcefilecontents",
            "-adaptresourcefilenames",
            "-applymapping",
            "-basedirectory",
            "-classobfuscationdictionary",
            "-dontnote",
            "-dump",
            "-include",
            "-injars",
            "-keepdirectories",
            "-flattenpackagehierarchy",
            "-keeppackagenames",
            "-libraryjars",
            "-obfuscationdictionary",
            "-optimizations",
            "-outjars",
            "-packageobfuscationdictionary",
            "-printconfiguration",
            "-printmapping",
            "-printusage",
            "-printseeds",
            "-renamesourcefileattribute",
            "-repackageclasses",
            "-target"
    };
    String[] PROGUARD_SPECIFIC_OPTION_NAMES = new String[]{
            "-adaptclassstrings",
            "-adaptresourcefilecontents",
            "-adaptresourcefilenames",
            "-dontnote",
            "-dump",
            "-keepdirectories",
            "-flattenpackagehierarchy",
            "-keeppackagenames",
            "-printconfiguration",
            "-printmapping",
            "-printusage",
            "-printseeds",
            "-renamesourcefileattribute",
            "-repackageclasses"
    };
    Set PROGUARD_SPECIFIC_OPTIONS = LiraUtils.createHashSetFrom(new ArrayCollection(PROGUARD_SPECIFIC_OPTION_NAMES));
}
