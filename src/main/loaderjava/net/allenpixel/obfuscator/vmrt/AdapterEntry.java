package net.allenpixel.obfuscator.vmrt;

import java.lang.invoke.MethodHandle;

/** Complete immutable successful binding. Its owner binds caller, actual Pool, codeId
 *  and ABI; it never contains invocation arguments, scratch storage or a Throwable. */
public final class AdapterEntry {
    final ProgramState program;
    final SiteSpec site;
    public final int siteId;
    public final int abi;
    public final Class<?> receiver;
    public final MethodHandle adapter;

    AdapterEntry(ProgramState program, SiteSpec site, MethodHandle adapter) {
        this.program = program;
        this.site = site;
        this.siteId = site.siteId;
        this.abi = program.abi;
        this.receiver = program.caller.lookup.lookupClass();
        this.adapter = adapter;
    }
}
