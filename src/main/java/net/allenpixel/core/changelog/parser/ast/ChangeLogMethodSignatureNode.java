package net.allenpixel.core.changelog.parser.ast;

import net.allenpixel.core.changelog.ChangeLogNameHolder;
import net.allenpixel.core.changelog.TypeNameSetter;
import net.allenpixel.core.changelog.parser.ChangeLogSimpleNode;

public abstract class ChangeLogMethodSignatureNode extends ChangeLogSimpleNode implements TypeNameSetter, ChangeLogNameHolder {
    public String methodName;
    public String argumentTypes;

    @Override
    public final void setParsedName(Object object) {
        this.methodName = (String) object;
    }

    public ChangeLogMethodSignatureNode(int ba) {
        super(ba);
    }

    @Override
    public final void setTypeName(Object object) {
        this.argumentTypes = (String) object;
    }
}
