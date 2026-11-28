"""Shared static checks for the frontend capability envelope."""

import re


def _splitmix64(value: int) -> int:
    mask = (1 << 64) - 1
    value = (value + 0x9E3779B97F4A7C15) & mask
    value = ((value ^ (value >> 30)) * 0xBF58476D1CE4E5B9) & mask
    value = ((value ^ (value >> 27)) * 0x94D049BB133111EB) & mask
    return (value ^ (value >> 31)) & mask


def expected_envelope_signed(seed_hex: str) -> int:
    mask = (1 << 64) - 1
    seed = int(seed_hex, 16) & mask
    z1 = _splitmix64((seed ^ 0x9E3779B97F4A7C15) & mask)
    z2 = _splitmix64((z1 ^ 0xBF58476D1CE4E5B9) & mask)
    z3 = _splitmix64((z2 ^ 0x94D049BB133111EB) & mask)
    code_mask = (z1 ^ (z1 >> 32)) & 0xFFFFFFFF
    string_mask = (z2 ^ (z2 >> 32)) & 0xFFFFFFFF
    vm_mask = (z3 ^ (z3 >> 32)) & 0xFFFFFFFF
    vm_mix = (vm_mask << 16) | (vm_mask >> 16)
    envelope = ((code_mask << 32) ^ string_mask ^ vm_mix ^ 0x4C49524153344F4B) & mask
    return envelope - (1 << 64) if envelope >= (1 << 63) else envelope


def parse_envelope_invokestatic_sites(javap_text: str) -> dict:
    """Find actual envelope call instructions and classify their enclosing methods."""
    call_re = re.compile(
        r"^\s*\d+:\s+invokestatic\s+#\d+\s+// Method "
        r"net/allenpixel/obfuscator/nativeloader/NativeLoader\.capabilityEnvelope:\(\)J\s*$"
    )
    class_re = re.compile(r"^(?:[\w-]+\s+)*(?:class|interface|enum)\s+([^\s<{]+)")
    method_re = re.compile(r"^ {2}(?!\s).*?(\S+)\([^)]*\)(?: throws .+)?;$")
    descriptor_re = re.compile(r"^\s*descriptor:\s*(\S+)$")
    current_class = "<unknown>"
    current_method = None
    current_desc = ""
    in_code = False
    sites = []
    by_path = {"flowClinit": 0, "indyResolver": 0, "stringLookup": 0, "other": 0}
    for line in javap_text.splitlines():
        class_match = class_re.match(line)
        if line.startswith("Classfile ") or class_match:
            current_class = class_match.group(1) if class_match else "<unknown>"
            current_method = None
            in_code = False
        elif line.startswith("  ") and line[2:3] not in (" ", ""):
            # javap indents member declarations by two spaces and attributes by more.
            method_match = method_re.match(line)
            if line.strip() == "static {};":
                current_method = "<clinit>"
            else:
                current_method = method_match.group(1) if method_match else None
            current_desc = ""
            in_code = False
        elif current_method and (descriptor_match := descriptor_re.match(line)):
            current_desc = descriptor_match.group(1)
        elif current_method and line == "    Code:":
            in_code = True
        elif line == "}" or line.strip().startswith(("LineNumberTable:", "StackMapTable:", "Exception table:")):
            in_code = False
        elif in_code and call_re.match(line):
            if current_method == "<clinit>":
                kind = "flowClinit"
            elif "Ljava/lang/invoke/MutableCallSite;" in current_desc.partition(")")[0]:
                kind = "indyResolver"
            elif current_desc.endswith(")Ljava/lang/String;"):
                kind = "stringLookup"
            else:
                kind = "other"
            by_path[kind] += 1
            sites.append(f"{current_class}.{current_method}{current_desc}[{kind}]")
    return {"total": len(sites), "byPath": by_path, "sites": sites}
