# Third-party notices

## FCEUmm / libretro-fceumm
- Upstream: https://github.com/libretro/libretro-fceumm
- License: GNU General Public License version 2 (GPL-2.0)
- The Android build workflow checks out this upstream source at build time into `core/fceumm`; it is not copied into this repository.

## JNI frontend bridge
- Adapted from the Android NES frontend source in https://github.com/frelixir/GameBox
- Upstream repository license: MIT
- Local changes include package-name adaptation and integration into XiaoLi GameHall.

## HQX image scaling
- Source: HQX implementation by Maxim Stepin and Cameron Zemek, distributed under LGPL-2.1-or-later.
- License headers are retained in the source files under `core/jni/hqx`.

## ROM files
No copyrighted game ROMs are distributed with this application. Users must supply game images they are legally entitled to use.


## NES ROM identification metadata
- Source: https://github.com/libretro/libretro-database
- Files: `dat/Nintendo - Nintendo Entertainment System.dat` and `metadat/no-intro/Nintendo - Nintendo Entertainment System.dat`
- License: Creative Commons Attribution-ShareAlike 4.0 International (CC BY-SA 4.0)
- The application includes a compact CRC32-to-title index derived from these metadata files. No ROM contents are included.

## Game box-art lookup
- Box-art images are fetched on demand from the RetroArch / libretro thumbnail service and cached locally. They are not bundled with the APK.

## MAME 2016 libretro arcade core
- Upstream source: https://github.com/libretro/mame2016-libretro
- Upstream core documentation: https://docs.libretro.com/library/mame2016/
- License: GNU General Public License version 2 or later (GPL-2.0-or-later); see the upstream `LICENSE.md`.
- The Android ARM64 shared core is fetched from the official Libretro buildbot at build time: https://buildbot.libretro.com/nightly/android/latest/arm64-v8a/mame2016_libretro_android.so.zip
- The app's JNI frontend is maintained in `core/jni/arcade_bridge.cpp`. No arcade ROMs or BIOS files are bundled. Users must supply ROM sets and BIOS files they are legally entitled to use. MAME 2016 expects ROM sets compatible with MAME 0.174.
