package net.allenpixel.obfuscator.core.log;

import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.Writer;
import java.util.HashMap;

public class DedupPrintWriter extends PrintWriter {
    public HashMap printedLines = LiraUtils.createHashMap();

    @Override
    public void println(String string) {
        if (this.printedLines.put(string, string) == null) {
            super.println(string);
        }
    }

    public DedupPrintWriter(Writer writer1) {
        super(writer1, true);
    }

    public DedupPrintWriter(OutputStream outputStream) {
        super(outputStream);
    }
}
