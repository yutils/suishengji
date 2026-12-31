#!/usr/bin/env python3
"""Stages the release APK (SuiShengJi_v{versionName}_release.apk) and AAB into dist/."""
import glob, os, shutil

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
os.makedirs(os.path.join(ROOT, "dist"), exist_ok=True)

apk_dir = os.path.join(ROOT, "app", "build", "outputs", "apk", "release")
apks = glob.glob(os.path.join(apk_dir, "*.apk"))
if not apks:
    raise SystemExit(f"No release APK found in {apk_dir}")
src_apk = max(apks, key=os.path.getmtime)
shutil.copy2(src_apk, os.path.join(ROOT, "dist", os.path.basename(src_apk)))
print("staged APK:", os.path.basename(src_apk))

aab_dir = os.path.join(ROOT, "app", "build", "outputs", "bundle", "release")
aabs = sorted(glob.glob(os.path.join(aab_dir, "*.aab")), key=os.path.getmtime)
if aabs:
    dst_aab = os.path.join(ROOT, "dist", "SuiShengJi-release.aab")
    shutil.copy2(aabs[-1], dst_aab)
    print("staged AAB:", os.path.basename(dst_aab))
