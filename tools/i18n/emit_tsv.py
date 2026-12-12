# -*- coding: utf-8 -*-
"""Emit locales/<dirname>.tsv from trans.TR and verify keys exist in master."""
import os, glob, re
W = os.path.dirname(os.path.abspath(__file__))
from trans import TR

# master keys
master = set()
for f in sorted(glob.glob(W + "/base.*")):
    for line in open(f, encoding="utf-8"):
        p = line.rstrip("\n").split("|", 2)
        if len(p) >= 2 and p[1] != "-":
            master.add(p[1])
for line in open(W + "/extra.txt", encoding="utf-8"):
    if line.strip():
        master.add(line.rstrip("\n").split("|", 2)[0])

os.makedirs(W + "/locales", exist_ok=True)
for dirname, tr in TR.items():
    out = W + "/locales/" + dirname + ".tsv"
    missing = [k for k in tr if k not in master]
    if missing:
        print(dirname, "UNKNOWN KEYS:", missing)
    with open(out, "w", encoding="utf-8") as o:
        for k, v in tr.items():
            o.write(f"{k}\t{v}\n")
    print(dirname, "tsv lines:", len(tr))
