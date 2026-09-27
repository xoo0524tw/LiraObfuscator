package net.allenpixel.core.archive;

import java.util.zip.ZipException;

public interface ArchivePathFilter {
    AcceptAllFileFilter ACCEPT_ALL = new AcceptAllFileFilter();

    String toFilterExpression() throws ZipException;

    boolean acceptsPath(Object object);
}
