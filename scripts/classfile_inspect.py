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


def verify_receipt(jar_path, report_path, backend, identities):
    report = json.loads(report_path.read_text(encoding="utf-8"))
    problems = []
    if report.get("schema") != "facet-conversion/1" or report.get("status") != "validated-candidate":
        return ["missing validated conversion receipt"]
    if report.get("artifactSha256") != sha(jar_path.read_bytes()):
        return ["receipt belongs to a different artifact"]
    explicit = [r for r in report.get("methods", []) if r.get("selection") == "explicit" and r.get("requestedBackend") == backend]
    if set(identities) != {r.get("requested") for r in explicit} or len(explicit) != len(identities):
        problems.append("receipt requested denominator differs from selection")
    with zipfile.ZipFile(jar_path) as jar:
        for row in explicit:
            if row.get("status") != "converted" or row.get("converted") is not True or row.get("actualBackend") != backend:
                problems.append("incomplete conversion for " + str(row.get("requested"))); continue
            owner, name, desc = row["resolved"].split("#")
            data = jar.read(owner + ".class")
            if sha(data) != row.get("artifactClassSha256"):
                problems.append("class hash mismatch: " + owner)
            member = methods(data).get((name, desc))
            if not member:
                problems.append("missing artifact method: " + row["resolved"]); continue
            if backend == "legacy-native" or row.get("nativeStub"):
                if not member["flags"] & 0x100 or "Code" in member["attrs"]:
                    problems.append("native body/flags mismatch: " + row["resolved"])
            elif member["code"] is None or sha(member["code"]) != row.get("stubSha256"):
                problems.append("VM stub mismatch: " + row["resolved"])
            if backend == "java-vm":
                if not isinstance(row.get("codeId"), int) or row["codeId"] < 0:
                    problems.append("VM codeId missing")
                if sha(jar.read(row["poolClass"] + ".class")) != row.get("poolSha256"):
                    problems.append("VM program pool mismatch")
        for bridge in report.get("nativeSemanticsBridges", []):
            owner, name, desc = bridge["bridge"].split("#")
            helper = methods(jar.read(owner + ".class")).get((name, desc))
            if (helper is None or helper["code"] is None or helper["flags"] & 0x100 or helper["flags"] & 0x1008 != 0x1008
                    or sha(helper["code"]) != bridge.get("codeSha256")):
                problems.append("JVM semantics bridge mismatch: " + bridge["bridge"])
            if not any(r.get("resolved") == bridge.get("source") and r.get("converted")
                       and r.get("requestedBackend") == "legacy-native" for r in report.get("methods", [])):
                problems.append("JVM semantics bridge source was not converted")
    return problems
