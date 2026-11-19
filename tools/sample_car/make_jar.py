"""カーパックのフォルダを jar に固める（配布済みの jar と CURSEFORGE.md は入れない）。

python make_jar.py <パックのフォルダ> <出力する jar>
"""
import os
import sys
import zipfile

pack, out = os.path.abspath(sys.argv[1]), sys.argv[2]
with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as jar:
    for root, dirs, files in os.walk(pack):
        for name in sorted(files):
            if name.endswith('.jar') or name == 'CURSEFORGE.md':
                continue
            full = os.path.join(root, name)
            jar.write(full, os.path.relpath(full, pack).replace(os.sep, '/'))
    print('\n'.join(jar.namelist()))
