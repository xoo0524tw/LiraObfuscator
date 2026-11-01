package net.allenpixel.obfuscator.vmrt;

/** Program data source implemented by the generated CodePool class. All arrays are
 *  materialized (decrypted) at class-init; accessors are straight field reads. */
public interface Pool {
    int abi();                      // RuntimeAbi.MAJOR this pool was generated for
    int features();                 // RuntimeAbi.FEATURE_* layouts the pool requires
    String generator();             // generator identity, checked against the runtime receipt
    int wCount(int codeId);         // minimum long-register count the frame must provide
    int rCount(int codeId);         // minimum reference-register count the frame must provide
    int[] sites(int codeId);        // header, fixed site rows, packed register inputs
    /** One adapter name per site row, encrypted (VM.decrypt, key+4, site row index);
     *  empty for legacy sites. Consulted only when {@link #features()} declares
     *  RuntimeAbi.FEATURE_TYPED_INVOKE, so pools generated before that feature never
     *  reach this method. */
    String[] adapters(int codeId);
    int[] code(int codeId);
    Object[] consts(int codeId);    // immutable template; caller Context owns resolved copies
    int opcodeKey();
    int[] handlers(int codeId);     // flat {origStart, origEnd, handlerVpc, catchCp} — may be empty
    int[] pcMap(int codeId);        // vpc -> original bytecode pc
    int excReg(int codeId);         // r-register receiving the exception at handler entry
    int key(int codeId);            // per-method stream key (string decrypt salt base)
    int checksum(int codeId);       // order-sensitive sum of the decrypted program stream
}
