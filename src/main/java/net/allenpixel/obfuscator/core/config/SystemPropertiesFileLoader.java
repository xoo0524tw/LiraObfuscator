package net.allenpixel.obfuscator.core.config;

import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.IOException;
import java.util.Iterator;
import java.util.Map;
import java.util.Properties;
import java.util.Map.Entry;

public class SystemPropertiesFileLoader {
    
    
    public static void loadSystemProperties() {
        try {
            Map<String, String> map1 = System.getenv();
            if (LiraUtils.getMapOrSystemProperty(
                            map1,
                            "LIRA_IMPORT_ENVIRONMENT",
                            "false"
                    )
                    .equals("true")) {
                Iterator iterator = map1.entrySet().iterator();

                while (iterator.hasNext()) {
                    Entry entry = (Entry) iterator.next();
                    if (System.getProperty((String) entry.getKey()) == null) {
                    }
                }
            }
        } catch (SecurityException securityException) {
        }

        File file1 = new File("lira.properties");
        if (file1.exists() && !file1.isDirectory()) {
            try {
                FileReader fileReader = new FileReader(file1);
                Throwable throwable2 = null;
                boolean bl = false ;

                try {
                    bl = true;
                    Properties properties1 = new Properties();
                    properties1.load(fileReader);
                    Iterator<String> iterator1 = properties1.stringPropertyNames().iterator();

                    while (iterator1.hasNext()) {
                        String string = iterator1.next();
                        System.setProperty(string, properties1.getProperty(string));
                    }

                    bl = false;
                } catch (Throwable throwable1) {
                    throwable2 = throwable1;
                    throw throwable1;
                } finally {
                    if (bl) {
                        if (throwable2 != null) {
                            try {
                                fileReader.close();
                            } catch (Throwable throwable) {
                                throwable2.addSuppressed(throwable);
                            }
                        } else {
                            fileReader.close();
                        }
                    }
                }

                fileReader.close();
            } catch (FileNotFoundException fileNotFoundException) {
                fileNotFoundException.printStackTrace();
            } catch (IOException iOException) {
                iOException.printStackTrace();
            }
        }
    }

    private SystemPropertiesFileLoader() {
    }
}
