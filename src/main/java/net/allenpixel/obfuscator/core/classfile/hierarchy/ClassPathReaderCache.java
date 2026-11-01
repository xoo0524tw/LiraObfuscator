package net.allenpixel.obfuscator.core.classfile.hierarchy;

import net.allenpixel.obfuscator.core.config.HiddenOptionFlags;
import net.allenpixel.obfuscator.core.exceptions.LiraException;
import net.allenpixel.obfuscator.core.util.NodeVisitor;
import net.allenpixel.obfuscator.core.util.ObservableModel;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ClassPathReaderCache implements NodeVisitor {
    private Map classCache;
    public ClassPathResolver resolver;
    public boolean resolverRetained = false;
    public LiraClasspath classpath;
    public final boolean caseSensitive;

    public static ClassPathResolver getResolver(ClassPathReaderCache classPathReaderCache) {
        return classPathReaderCache.resolver;
    }

    public ClassPathReaderCache(LiraClasspath liraClasspath, boolean caseSensitive) throws LiraException, IOException {
        this.classpath = liraClasspath;
        this.caseSensitive = caseSensitive;
        liraClasspath.addObserver(this);
        this.reset();
    }

    public void close() {
        if (this.resolver != null) {
            this.resolver.close();
        }

        if (this.classpath != null) {
            this.classpath.closeJrtFileSystem();
        }

        this.classCache = null;
    }

    public static Map getClassCache(ClassPathReaderCache classPathReaderCache) {
        return classPathReaderCache.classCache;
    }

    public static boolean setResolverRetained(ClassPathReaderCache classPathReaderCache) {
        return classPathReaderCache.resolverRetained = true;
    }

    public void reset() throws LiraException, IOException {
        if (!this.resolverRetained && this.resolver != null) {
            this.resolver.close();
        }

        this.resolver = new ClassPathResolver(this.classpath.getClasspath());
        this.resolverRetained = false;
        this.classCache = HiddenOptionFlags.USE_PARALLEL ? new ConcurrentHashMap() : LiraUtils.createHashMap();
    }

    public Integer getClasspathRelease() {
        return this.classpath.getReleaseVersion();
    }

    public static void resetCache(ClassPathReaderCache classPathReaderCache) throws LiraException, IOException {
        classPathReaderCache.reset();
    }

    public static LiraClasspath getClasspath(ClassPathReaderCache classPathReaderCache) {
        return classPathReaderCache.classpath;
    }

    @Override
    public void handleObservedChange(ObservableModel observableModel1, Object object, Object object1, Object object2) throws LiraException, IOException {
        this.reset();
    }
}
