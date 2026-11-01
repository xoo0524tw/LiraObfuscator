package net.allenpixel.obfuscator.core.xml;

import net.allenpixel.obfuscator.core.classfile.ProgramClass;
import net.allenpixel.obfuscator.core.classfile.hierarchy.ClassHierarchyNode;
import net.allenpixel.obfuscator.core.util.LiraStringUtils;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.Map;
import java.util.StringTokenizer;

public class PropertiesClassRefScanner {
    public PropertiesClassRefScanner(BufferedReader bufferedReader, String string, Map map1) throws IOException {
        String string1;
        while ((string1 = bufferedReader.readLine()) != null) {
            int ba = LiraStringUtils.skipWhitespace(string1, 0);
            String string2;
            if (ba > 0) {
                string2 = string1.substring(ba);
            } else {
                string2 = string1;
            }

            if (!string2.isEmpty() && string2.charAt(0) != '#' && string2.charAt(0) != '!') {
                boolean bl = false;
                StringTokenizer stringTokenizer = new StringTokenizer(string2, " \t=:\\!#", true);

                while (stringTokenizer.hasMoreTokens()) {
                    String string3 = stringTokenizer.nextToken();
                    if (string3.length() == 1) {
                        if (string3.equals(":") || string3.equals("=")) {
                            bl = true;
                        }
                    } else if (bl) {
                        String string4 = LiraUtils.dotsToSlashes(string3);
                        if (!string4.endsWith(";")
                                && string4.indexOf("[") == -1
                                && string4.indexOf(".") == -1
                                && string4.indexOf("<") == -1
                                && string4.indexOf(">") == -1) {
                            ProgramClass programClass1 = ClassHierarchyNode.findProgramClass(string4);
                            if (programClass1 != null) {
                                map1.put(programClass1, "Referenced in '" + string + "'");
                            }
                        }
                    }
                }
            }
        }
    }
}
