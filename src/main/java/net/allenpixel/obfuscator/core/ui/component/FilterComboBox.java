package net.allenpixel.obfuscator.core.ui.component;

import java.awt.event.ItemEvent;
import java.awt.event.ItemListener;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JComboBox;

public class FilterComboBox extends JComboBox implements ItemListener, FileChooserComponent {
    public DefaultComboBoxModel comboModel;

    @Override
    public void itemStateChanged(ItemEvent itemEvent) {
        if (itemEvent.getStateChange() == 1) {
            LiraFileFilter liraFileFilter = (LiraFileFilter) this.getSelectedItem();
            this.firePropertyChange("fileFilterChanged", null, liraFileFilter);
        }
    }

    public void initFilters(LiraFileFilter[] liraFileFilters) {
        this.comboModel = new DefaultComboBoxModel();
        FilterComboBox filterComboBox2;
        DefaultComboBoxModel defaultComboBoxModel;
        if (liraFileFilters != null && liraFileFilters.length != 0) {
            for (int i = 0; i < liraFileFilters.length; i++) {
                this.comboModel.addElement(liraFileFilters[i]);
            }

            filterComboBox2 = this;
            defaultComboBoxModel = this.comboModel;
        } else {
            this.comboModel.addElement(new AllFilesFilter());
            filterComboBox2 = this;
            defaultComboBoxModel = this.comboModel;
        }

        filterComboBox2.setModel(defaultComboBoxModel);
        this.setSelectedIndex(0);
        this.addItemListener(this);
        this.setToolTipText("File types to display");
    }

    public FilterComboBox(LiraFileFilter[] liraFileFilters) {
        LiraFileFilter[] liraFileFilters1 = liraFileFilters;
        this.initFilters(liraFileFilters1);
    }
}
