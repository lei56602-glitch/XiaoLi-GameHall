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
