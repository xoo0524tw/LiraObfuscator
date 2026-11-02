"""Check the packaged JDK-17 tool and its separately compiled Java-8 surfaces."""
import argparse
import collections
from pathlib import Path
import struct
import subprocess
import tempfile
import zipfile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--tool-jar', type=Path, required=True)
    parser.add_argument('--java8', type=Path, required=True)
    args = parser.parse_args()
    with zipfile.ZipFile(args.tool_jar) as jar:
        names = jar.namelist()
        assert len(set(names)) == len(names), 'Duplicate JAR entries'
        manifest = jar.read('META-INF/MANIFEST.MF').decode()
        assert 'Main-Class: net.allenpixel.obfuscator.Lira\r\n' in manifest
        for name in names:
            if name.endswith('/'):
                assert any(other.startswith(name) and not other.endswith('/') for other in names), name
        counts = collections.Counter()
        for name in names:
            if not name.endswith('.class') or not name.startswith('net/allenpixel/obfuscator/'):
                continue
            data = jar.read(name)
            major = struct.unpack('>H', data[6:8])[0]
            java8 = any(name.startswith('net/allenpixel/obfuscator/' + package + '/')
                        for package in ('annotation', 'vmrt', 'nativeloader'))
            assert major == (52 if java8 else 61), (name, major)
            counts['java8' if java8 else 'java17'] += 1
            for package, prefix in (('vmrt', 'vmrt'), ('nativeloader', 'nativetool')):
                if name.startswith('net/allenpixel/obfuscator/' + package + '/'):
                    assert jar.read(prefix + '/loader-classes/' + name) == data, name
        assert counts['java8'] >= 18 and counts['java17'] > 0, counts
        for name in ('nativetool/jnic_interp.c', 'nativetool/jnic_interp.h',
                     'nativetool/build-provenance.json',
                     'net/allenpixel/obfuscator/nativetool/Main.class',
                     'org/objectweb/asm/ClassReader.class', 'org/apache/tools/ant/Task.class'):
            assert jar.read(name), name
    with tempfile.TemporaryDirectory(prefix='lira-annotations-') as temporary:
        directory = Path(temporary)
        source = directory / 'AnnotationConsumer.java'
        source.write_text('import net.allenpixel.obfuscator.annotation.*;\n'
                          '@LiraClassLevel public class AnnotationConsumer {\n'
                          ' @Virtualize public static int value() { return 42; }\n'
                          ' public static void main(String[] a) { System.out.println(value()); }\n'
                          '}\n', encoding='utf-8')
        javac = args.java8.with_name('javac.exe' if args.java8.suffix == '.exe' else 'javac')
        subprocess.run([str(javac), '-cp', str(args.tool_jar.resolve()), '-d', str(directory),
                        str(source)], check=True)
        result = subprocess.run([str(args.java8), '-Xverify:all', '-cp', str(directory),
                                 'AnnotationConsumer'], check=True, capture_output=True, text=True)
        assert result.stdout.strip() == '42', result.stdout
    print('Unified packaging passed: ' + str(dict(counts)))


if __name__ == '__main__':
    main()
