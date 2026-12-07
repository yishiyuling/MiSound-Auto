#!/usr/bin/env python
# 把 classes.dex 塞进 aapt2 产出的 base.apk，保持其它条目不变
import sys, zipfile

src, dex, dst = sys.argv[1], sys.argv[2], sys.argv[3]

with zipfile.ZipFile(src) as zin:
    names = zin.namelist()
    with zipfile.ZipFile(dst, 'w', zipfile.ZIP_DEFLATED) as zout:
        for info in zin.infolist():
            if info.filename == 'classes.dex':
                continue
            zout.writestr(info, zin.read(info.filename))
        zout.write(dex, 'classes.dex')

print('packed:', dst, 'entries:', len(names) + 1)
