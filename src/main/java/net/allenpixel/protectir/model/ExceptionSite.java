package net.allenpixel.protectir.model;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Ordered exception handler routing for a may-throw IR instruction. */
public final class ExceptionSite {
    public static final class HandlerEdge {
        public final String catchType; // internal class name, or null for catch-all (finally)
        public final int handlerBlockId;
        public final int startPc;
        public final int endPc;
        public final int handlerPc;

        public HandlerEdge(String catchType, int handlerBlockId, int startPc, int endPc, int handlerPc) {
            this.catchType = catchType;
            this.handlerBlockId = handlerBlockId;
            this.startPc = startPc;
            this.endPc = endPc;
            this.handlerPc = handlerPc;
        }
    }

    public final int sourcePc;
    public final List<HandlerEdge> handlers;

    public ExceptionSite(int sourcePc, List<HandlerEdge> handlers) {
        this.sourcePc = sourcePc;
        this.handlers = Collections.unmodifiableList(List.copyOf(Objects.requireNonNull(handlers, "handlers")));
    }

    public boolean hasHandlers() {
        return !handlers.isEmpty();
    }
}
