package net.allenpixel.core.proguard;

public interface ProGuardFilterReceiver {
    boolean addArchiveFilter(Object object);

    boolean addFileFilter(Object object);
}
