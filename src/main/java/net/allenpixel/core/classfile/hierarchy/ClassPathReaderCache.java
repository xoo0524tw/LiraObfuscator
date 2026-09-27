package net.allenpixel.core.classfile.hierarchy;

import net.allenpixel.core.config.HiddenOptionFlags;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.util.NodeVisitor;
import net.allenpixel.core.util.ObservableModel;
import net.allenpixel.core.util.FacetUtils;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ClassPathReaderCache implements NodeVisitor {
    private Map classCache;
    public ClassPathResolver resolver;
    public boolean resolverRetained = false;
    public FacetClasspath classpath;
    public final boolean caseSensitive;

    public static ClassPathResolver getResolver(ClassPathReaderCache classPathReaderCache) {
        return classPathReaderCache.resolver;
    }

    public ClassPathReaderCache(FacetClasspath facetClasspath, boolean caseSensitive) throws FacetException, IOException {
        this.classpath = facetClasspath;
        this.caseSensitive = caseSensitive;
        facetClasspath.addObserver(this);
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

    public void reset() throws FacetException, IOException {
        if (!this.resolverRetained && this.resolver != null) {
            this.resolver.close();
        }

        this.resolver = new ClassPathResolver(this.classpath.getClasspath());
        this.resolverRetained = false;
        this.classCache = HiddenOptionFlags.USE_PARALLEL ? new ConcurrentHashMap() : FacetUtils.createHashMap();
    }

    public Integer getClasspathRelease() {
        return this.classpath.getReleaseVersion();
    }

    public static void resetCache(ClassPathReaderCache classPathReaderCache) throws FacetException, IOException {
        classPathReaderCache.reset();
    }

    public static FacetClasspath getClasspath(ClassPathReaderCache classPathReaderCache) {
        return classPathReaderCache.classpath;
    }

    @Override
    public void handleObservedChange(ObservableModel observableModel1, Object object, Object object1, Object object2) throws FacetException, IOException {
        this.reset();
    }
}
