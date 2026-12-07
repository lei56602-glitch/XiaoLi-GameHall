#!/usr/bin/env python3
"""Fail the Android build when the MAME core has an unresolved ELF dependency."""
import os
import re
import subprocess
import sys

CORE = sys.argv[1]
LIBDIR = sys.argv[2]
SYSTEM_LIBS = {
    "libandroid.so", "libc.so", "libdl.so", "liblog.so", "libm.so",
    "libz.so", "libjnigraphics.so", "libEGL.so", "libGLESv1_CM.so",
    "libGLESv2.so", "libOpenSLES.so", "libmediandk.so", "libvulkan.so",
    "libaaudio.so", "libcamera2ndk.so", "libnativewindow.so",
    "libsync.so", "libstdc++.so", "libgcc.so",
}
seen = set()
errors = []

def needed(path):
    out = subprocess.check_output(["readelf", "-d", path], text=True, errors="replace")
    return re.findall(r"Shared library: \\[(.*?)\\]", out)

def inspect(path):
    path = os.path.realpath(path)
    if path in seen:
        return
    seen.add(path)
    for name in needed(path):
        if name in SYSTEM_LIBS:
            continue
        candidate = os.path.join(LIBDIR, name)
        if os.path.isfile(candidate):
            inspect(candidate)
        else:
            errors.append(f"{os.path.basename(path)} -> MISSING {name}")

if not os.path.isfile(CORE):
    sys.exit(f"ERROR: MAME core not found: {CORE}")
inspect(CORE)
if errors:
    print("\\n".join(errors), file=sys.stderr)
    sys.exit("ERROR: unresolved MAME ELF dependencies; refusing to build APK")
print("ELF dependency audit passed.")
for path in sorted(seen):
    print(f"  {path}")
