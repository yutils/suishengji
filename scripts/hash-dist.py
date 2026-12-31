#!/usr/bin/env python3
import hashlib, glob, os
root = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "dist"))
files = sorted(glob.glob(os.path.join(root, "*.apk")) + glob.glob(os.path.join(root, "*.aab")))
with open(os.path.join(root, "SHA256SUMS.txt"), "w", encoding="utf-8") as f:
    for p in files:
        h = hashlib.sha256(open(p, "rb").read()).hexdigest()
        f.write(f"{h}  {os.path.basename(p)}\n")
print("SHA256SUMS.txt written for", len(files), "files")
