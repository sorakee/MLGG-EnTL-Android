"""Fill android/patcher/app/src/main/assets for the patcher app.

    android/.venv/Scripts/python -I android/make_patcher_assets.py

  libggxen.so            Frida Gadget (android/tools/frida-gadget-*-android-arm64.so, newest)
  agent.js, loader.js    android/agent/dist/ (run `npm run build` in android/agent first)
  libmain/<sha256>.so    for every android/apk/*/*.apk: its libmain.so with libggxen.so added to DT_NEEDED,
                         named by the SHA-256 of the original (the patcher looks it up that way). A Google Play
                         build keeps its native libraries in a split APK, so any APK in the folder may carry it.
                         libmain.so only changes with the Unity version; a new one needs a new patcher release.
                         Its segments are aligned for 16 KB memory pages (elf16k.py), like the game's own.
"""
import hashlib, io, shutil, sys, zipfile
from pathlib import Path

import lief

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))  # -I leaves the script's folder off the path
from elf16k import PAGE, align_16k, min_load_alignment  # noqa: E402

ASSETS = HERE / 'patcher/app/src/main/assets'


def patched_libmain(data: bytes) -> bytes:
    elf = lief.ELF.parse(io.BytesIO(data))
    if 'libggxen.so' not in list(elf.libraries):
        elf.add_library('libggxen.so')
    b = lief.ELF.Builder(elf)
    b.build()
    return align_16k(bytes(b.get_build()))


def main():
    sys.stdout.reconfigure(encoding='utf-8')
    (ASSETS / 'libmain').mkdir(parents=True, exist_ok=True)
    gadget = sorted((HERE / 'tools').glob('frida-gadget-*-android-arm64.so'))[-1]
    if min_load_alignment(gadget.read_bytes()) < PAGE:
        sys.exit(f'{gadget.name} is not aligned for 16 KB pages')
    shutil.copyfile(gadget, ASSETS / 'libggxen.so')
    agent = HERE / 'agent/dist/agent.js'
    loader = HERE / 'agent/dist/loader.js'
    shutil.copyfile(agent, ASSETS / 'agent.js')
    shutil.copyfile(loader, ASSETS / 'loader.js')
    print(f'gadget {gadget.name}, agent {agent.stat().st_size:,} bytes, loader {loader.stat().st_size:,} bytes')
    seen = {}
    written = set()
    for apk in sorted((HERE / 'apk').glob('*/*.apk')):
        with zipfile.ZipFile(apk) as z:
            if 'lib/arm64-v8a/libmain.so' not in z.namelist():
                continue
            data = z.read('lib/arm64-v8a/libmain.so')
        sha = hashlib.sha256(data).hexdigest()
        seen.setdefault(sha, []).append(f'{apk.parent.name}/{apk.name}')
        out = ASSETS / 'libmain' / f'{sha}.so'
        if sha not in written:  # always rebuilt: an asset from an older version of this script may be stale
            out.write_bytes(patched_libmain(data))
            written.add(sha)
    for sha, apks in seen.items():
        print(f'libmain {sha[:16]}… from {", ".join(apks)}')


if __name__ == '__main__':
    main()
