package net.allenpixel.core.ui;

import net.allenpixel.core.classfile.MemberInfo;
import net.allenpixel.core.ui.component.MemberListNode;
import net.allenpixel.core.util.FacetUtils;

import javax.swing.JList;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;

public class BrowserMemberListListener implements ListSelectionListener {
    public FacetMainWindow mainWindow;
    public MemberListNode memberListNode;

    @Override
    public void valueChanged(ListSelectionEvent listSelectionEvent) {
        try {
            if (!listSelectionEvent.getValueIsAdjusting()) {
                int selectedIndex = ((JList) listSelectionEvent.getSource()).getSelectedIndex();
                if (selectedIndex > -1) {
                    MemberInfo memberInfo1 = this.memberListNode.getMember(selectedIndex);
                    this.mainWindow.showMemberProperties(memberInfo1);
                }
            }
        } catch (Throwable throwable) {
            throw FacetUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public BrowserMemberListListener(MemberListNode memberListNode1, FacetMainWindow facetMainWindow) {
        this.mainWindow = facetMainWindow;
        this.memberListNode = memberListNode1;
    }
}
