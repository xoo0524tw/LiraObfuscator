package dep;

/** Inherits dep.Base without redeclaring anything: javac emits super references from
 *  probe.Leaf with dep/Middle as the symbolic owner while the members are actually
 *  declared in dep.Base (the inherited-owner shape of AUDIT-P1-R7-R9-2026-10-16 R10). */
public class Middle extends Base {
}
