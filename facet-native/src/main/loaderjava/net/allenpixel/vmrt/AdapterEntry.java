package net.allenpixel.vmrt;

/** One completely built adapter, published into a ProgramState slot by compare-and-set.
 *  Every field is final: an entry that becomes visible through the cache is complete.
 *  The adapter payload is intentionally untyped until the typed invoke/field routes land. */
public final class AdapterEntry {
    public final int siteId;
    public final int abi;
    public final Class<?> receiver;
    public final Object adapter;
    public final String bodyHash;

    AdapterEntry(int siteId, int abi, Class<?> receiver, Object adapter, String bodyHash) {
        this.siteId = siteId;
        this.abi = abi;
        this.receiver = receiver;
        this.adapter = adapter;
        this.bodyHash = bodyHash;
    }
}
