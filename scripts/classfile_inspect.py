"""Independent read-only classfile/packed-artifact checks for conversion receipts."""
import hashlib
import io
import json
import struct
import zipfile


def sha(data):
    return hashlib.sha256(data).hexdigest()


def methods(data):
    stream = io.BytesIO(data)

    def u(n):
        raw = stream.read(n)
        if len(raw) != n:
            raise ValueError("truncated classfile")
        return int.from_bytes(raw, "big")

    if u(4) != 0xCAFEBABE:
        raise ValueError("not a classfile")
    u(4)
    count = u(2)
    cp = [None] * count
    i = 1
    while i < count:
        tag = u(1)
        if tag == 1:
            cp[i] = stream.read(u(2)).decode("utf-8", errors="surrogateescape")
        elif tag in (3, 4): u(4)
        elif tag in (5, 6): u(8); i += 1
        elif tag in (7, 8, 16, 19, 20): u(2)
        elif tag in (9, 10, 11, 12, 17, 18): u(4)
        elif tag == 15: u(3)
        else: raise ValueError("invalid constant tag")
        i += 1
    u(6)
    for _ in range(u(2)): u(2)

    def members():
        result = {}
        for _ in range(u(2)):
            flags, name, desc = u(2), cp[u(2)], cp[u(2)]
            attrs = {}
            for _ in range(u(2)):
                key, size = cp[u(2)], u(4)
                if key in attrs: raise ValueError("duplicate member attribute")
                attrs[key] = stream.read(size)
                if len(attrs[key]) != size: raise ValueError("truncated attribute")
            code = attrs.get("Code")
            if code is not None:
                size = struct.unpack_from(">I", code, 4)[0]
                code = code[8:8+size]
            if (name, desc) in result: raise ValueError("duplicate method")
            result[name, desc] = dict(flags=flags, code=code, attrs=attrs)
        return result
    members()  # fields
    return members()


def verify_receipt(jar_path, report_path, backend, identities, native_input=None):
    report = json.loads(report_path.read_text(encoding="utf-8"))
    problems = []
    if report.get("schema") not in ("lira-conversion/1", "lira-conversion/2") or report.get("status") != "validated-candidate":
        return ["missing validated conversion receipt"]
    if report.get("schema") == "lira-conversion/2" and backend in ("legacy-native", "direct-native", "native-vm"):
        if native_input is None:
            problems.append("native pass input is required for a v2 receipt")
        if not all(key in report for key in ("nativePassInputSha256", "nativePassInputClasses", "autoRuntimeMethods")):
            problems.append("native pass binding metadata missing")
    if report.get("artifactSha256") != sha(jar_path.read_bytes()):
        return ["receipt belongs to a different artifact"]
    explicit = [r for r in report.get("methods", []) if r.get("selection") == "explicit" and r.get("requestedBackend") == backend]
    if set(identities) != {r.get("requested") for r in explicit} or len(explicit) != len(identities):
        problems.append("receipt requested denominator differs from selection")
    with zipfile.ZipFile(jar_path) as jar:
        if native_input is not None and "nativePassInputSha256" in report:
            if sha(native_input.read_bytes()) != report["nativePassInputSha256"]:
                problems.append("native pass input hash mismatch")
            with zipfile.ZipFile(native_input) as source:
                auto = report.get("autoRuntimeMethods", [])
                origins = report.get("vmRuntimeOrigins", {})
                if auto and sha(source.read(report["vmProgramPoolClass"] + ".class")) != report.get("vmProgramPoolSha256"):
                    problems.append("VM intermediate pool hash mismatch")
                for row in [r for r in report.get("methods", []) if r.get("inputBinding") == "native-pass-input"] + auto:
                    owner, name, desc = row["resolved"].split("#")
                    data = source.read(owner + ".class")
                    if sha(data) != row.get("inputClassSha256") or sha(data) != report["nativePassInputClasses"].get(owner):
                        problems.append("native source class binding mismatch: " + row["resolved"])
                for row in auto:
                    owner, name, desc = row["resolved"].split("#")
                    before = methods(source.read(owner + ".class")).get((name, desc))
                    after = methods(jar.read(owner + ".class")).get((name, desc))
                    if before is None or after is None:
                        problems.append("auto runtime method missing: " + row["resolved"]); continue
                    kind = row.get("originKind")
                    origin = row.get("originIdentity", "")
                    original_owner = origins.get(owner)
                    if owner == report.get("vmProgramPoolClass"):
                        original_owner = "<generated-program-pool>"
                    original_desc = desc
                    for renamed in sorted(origins, key=len, reverse=True):
                        original_desc = original_desc.replace(renamed, origins[renamed])
                    expected_origin = str(original_owner) + "#" + name + "#" + original_desc
                    if ((kind == "injected-runtime" and not origin.startswith("net/allenpixel/obfuscator/vmrt/"))
                            or (kind == "generated-program-pool" and not origin.startswith("<generated-program-pool>#"))
                            or kind not in ("injected-runtime", "generated-program-pool") or origin != expected_origin):
                        problems.append("auto runtime origin missing: " + row["resolved"])
                    if row.get("status") == "converted" and row.get("converted") is True:
                        if not after["flags"] & 0x100 or after["code"] is not None:
                            problems.append("auto native conversion mismatch: " + row["resolved"])
                    elif row.get("status") == "rejected" and row.get("converted") is False and row.get("reasonCode"):
                        code = after["code"]
                        preserved = (code == before["code"] or (name == "<clinit>" and code is not None
                                     and before["code"] is not None and code.endswith(before["code"])))
                        if not preserved or after["flags"] & 0x100:
                            problems.append("auto refused body was changed: " + row["resolved"])
                    else:
                        problems.append("incomplete auto runtime accounting: " + row["resolved"])
        for row in explicit:
            allowed_actual = (backend,)
            if backend == "legacy-native" and report.get("nativeMode") == "direct-auto":
                allowed_actual = ("legacy-native", "direct-native")
            elif backend == "legacy-native" and report.get("nativeMode") == "native-vm-auto":
                allowed_actual = ("legacy-native", "native-vm")
            if row.get("status") != "converted" or row.get("converted") is not True or row.get("actualBackend") not in allowed_actual:
                problems.append("incomplete conversion for " + str(row.get("requested"))); continue
            owner, name, desc = row["resolved"].split("#")
            data = jar.read(owner + ".class")
            if sha(data) != row.get("artifactClassSha256"):
                problems.append("class hash mismatch: " + owner)
            member = methods(data).get((name, desc))
            if not member:
                problems.append("missing artifact method: " + row["resolved"]); continue
            if backend in ("legacy-native", "direct-native", "native-vm") or row.get("nativeStub"):
                if not member["flags"] & 0x100 or "Code" in member["attrs"]:
                    problems.append("native body/flags mismatch: " + row["resolved"])
            elif member["code"] is None or sha(member["code"]) != row.get("stubSha256"):
                problems.append("VM stub mismatch: " + row["resolved"])
            if backend == "java-vm":
                if not isinstance(row.get("codeId"), int) or row["codeId"] < 0:
                    problems.append("VM codeId missing")
                if sha(jar.read(row["poolClass"] + ".class")) != row.get("poolSha256"):
                    problems.append("VM program pool mismatch")
        for bridge in report.get("nativeSemanticsBridges", []) + report.get("vmSemanticsBridges", []):
            owner, name, desc = bridge["bridge"].split("#")
            helper = methods(jar.read(owner + ".class")).get((name, desc))
            if (helper is None or helper["code"] is None or helper["flags"] & 0x100 or helper["flags"] & 0x1008 != 0x1008
                    or sha(helper["code"]) != bridge.get("codeSha256")):
                problems.append("JVM semantics bridge mismatch: " + bridge["bridge"])
            if not any(r.get("resolved") == bridge.get("source") and r.get("converted")
                       and (r.get("requestedBackend") == "java-vm" if bridge in report.get("vmSemanticsBridges", [])
                            else r.get("requestedBackend") in ("legacy-native", "direct-native", "native-vm"))
                       for r in report.get("methods", [])):
                problems.append("JVM semantics bridge source was not converted")
    return problems
