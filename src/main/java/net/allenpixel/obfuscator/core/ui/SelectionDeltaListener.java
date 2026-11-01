package net.allenpixel.obfuscator.core.ui;

import net.allenpixel.obfuscator.core.ui.component.PlatformAwareJList;
import net.allenpixel.obfuscator.core.ui.component.SelectionChangeReceiver;
import net.allenpixel.obfuscator.core.util.ObservableHolder;
import net.allenpixel.obfuscator.core.util.LiraUtils;

import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;

public class SelectionDeltaListener implements ListSelectionListener {
    public int[] previousSelection = new int[0];
    public SelectionChangeReceiver selectionReceiver;

    public SelectionDeltaListener(SelectionChangeReceiver selectionChangeReceiver) {
        this.selectionReceiver = selectionChangeReceiver;
    }

    @Override
    public void valueChanged(ListSelectionEvent listSelectionEvent) {
        try {
            int[] selectedIndices = ((PlatformAwareJList) listSelectionEvent.getSource()).getSelectedIndices();
            ObservableHolder observableHolder = new ObservableHolder();
            ObservableHolder observableHolder1 = new ObservableHolder();
            LiraUtils.diffSortedIntArrays(this.previousSelection, selectedIndices, observableHolder, observableHolder1);
            this.selectionReceiver.handleSelectionDelta((int[]) observableHolder.getValue(), (int[]) observableHolder1.getValue());
        } catch (Throwable throwable) {
            throw LiraUtils.<RuntimeException>sneakyThrow(throwable);
        }
    }

    public void setPreviousSelection(int[] previousSelection) {
        this.previousSelection = previousSelection;
    }
}
