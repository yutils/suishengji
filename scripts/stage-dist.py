#!/usr/bin/env python3
"""Stages release APKs (custom timestamped names supported) and AAB into dist/ with clean names."""
import glob, os, shutil

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))

def newest_apk(subdir):
    d = os.path.join(ROOT, "app", "build", "outputs", "apk", subdir, "release")
    files = glob.glob(os.path.join(d, "*.apk"))
    if not files:
        raise SystemExit(f"No release APK found in {d}")
    return max(files, key=os.path.getmtime)

store_apk = newest_apk("store")
pure_apk = newest_apk("pure")

# Extract version name from APK filename (SuiShengJi_vX.Y.Z_timestamp_release.apk) or keep original name
for src, label in [(store_apk, "store"), (pure_apk, "pure-offline")]:
    base = os.path.basename(src)
    # Keep user's versioned name but add flavor tag so users can tell them apart in GitHub Releases
    if label == "pure-offline":
        out_name = base.replace(".apk", "-pure.apk")
    else:
        out_name = base
    dst = os.path.join(ROOT, "dist", out_name)
    shutil.copy2(src, dst)
    print("staged:", out_name)

aab_dir = os.path.join(ROOT, "app", "build", "outputs", "bundle", "storeRelease")
aabs = glob.glob(os.path.join(aab_dir, "*.aab"))
if aabs:
    shutil.copy2(aabs[0], os.path.join(ROOT, "dist", "SuiShengJi-store-release.aab"))
    print("staged AAB:", os.path.basename(aabs[0]))
