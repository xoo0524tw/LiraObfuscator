package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.classfile.MemberInfo;
import net.allenpixel.obfuscator.core.ui.component.MemberListNode;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import javax.swing.JList;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;

public class BrowserMemberListListener implements ListSelectionListener {
    public LiraMainWindow mainWindow;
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
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public BrowserMemberListListener(MemberListNode memberListNode1, LiraMainWindow liraMainWindow) {
        this.mainWindow = liraMainWindow;
        this.memberListNode = memberListNode1;
    }
}
