package net.allenpixel.core.ui;

import net.allenpixel.core.classfile.FieldInfo;
import net.allenpixel.core.classfile.hierarchy.ClassRepository;
import net.allenpixel.core.exceptions.InvalidEditException;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.ui.component.PlatformAwareJList;
import net.allenpixel.core.util.ListenerRegistry;

import java.io.IOException;
import javax.swing.DefaultListModel;

public class FieldModifierListModel extends MemberPropertiesPanel {
    @Override
    public void initModifierIndices() {
        super.initModifierIndices();
        super.staticIndex = 0;
        super.finalIndex = 1;
        super.volatileIndex = 2;
        super.transientIndex = 3;
    }

    public FieldModifierListModel(FieldInfo fieldInfo, ClassRepository classRepository1, FacetMainWindow facetMainWindow, ListenerRegistry listenerRegistry1) {
        super(fieldInfo, classRepository1, facetMainWindow, listenerRegistry1);
    }

    @Override
    public void applyAccessFlags(int ba) throws FacetException, IOException {
        if ((ba & 16) != 0 && (ba & 64) != 0) {
            throw new InvalidEditException("An field cannot be final and volatile");
        }

        if (!super.memberInfo.getOwningClass().isInterface() || (ba & 8) != 0 && (ba & 16) != 0 && (ba & 1) != 0) {
            synchronized (super.classRepository) {
                super.memberInfo.setAccessFlags(ba);
            }
        } else {
            throw new InvalidEditException("Fields in Interfaces must be public, static and final");
        }
    }

    @Override
    public void renameMember(Object object) throws FacetException, IOException {
        String string = (String) object;
        synchronized (super.classRepository) {
            super.classRepository.renameField((FieldInfo) super.memberInfo, string);
        }
    }

    @Override
    public int getRetainedFlagsMask() {
        return -224;
    }

    @Override
    public void populateModifierList(PlatformAwareJList platformAwareJList) {
        DefaultListModel defaultListModel = (DefaultListModel) platformAwareJList.getModel();
        defaultListModel.addElement("static");
        defaultListModel.addElement("final");
        defaultListModel.addElement("volatile");
        defaultListModel.addElement("transient");
    }
}
