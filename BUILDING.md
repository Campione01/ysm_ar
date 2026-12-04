# Building YSM AR

There is no Gradle project. `build.py` calls `javac --release 21` and `jar` directly. NeoForge 1.21.1 runs Mojang names, so the classes are used as compiled, without remapping. The native library is not built here: it is in the repository as a file (see below).

## What Is Needed

- Python 3.8 or newer.
- A JDK 21 or newer, with `javac`, `jar` and `java` in its `bin` folder. The released jar was built with javac 21.0.11.
- A Minecraft 1.21.1 installation with NeoForge 21.1.x: its `libraries` folder and the version manifest (JSON) of its NeoForge profile. The manifest has to list the libraries of the game; when a launcher keeps the vanilla libraries in a manifest of their own, give both files as a list.
- The Minecraft and NeoForge classes in one jar with Mojang names. The ModDevGradle plugin of NeoForge writes such a jar to `build/moddev/artifacts/neoforge-<version>-merged.jar` of any mod project that is set up for that NeoForge version.
- The jar of Accelerated Rendering 1.0.14 (`acceleratedrendering-1.0.14-1.21.1-alpha.jar`), the build the released jar was compiled against. Compiled against 1.0.16 or 1.0.17, the sources give the same class files.

Yes Steve Model is not needed to build: the mod reaches it by reflection only, and the names of its classes and members the mod uses are written in `src/main/java/ysmar/hooks/HookTable.java`. Only the Windows x64 natives are taken from the manifest, and the script has only been run on Windows.

## Steps

1. Copy `build.example.json` to `build.local.json` and enter your paths. A path is absolute or relative to this folder; forward slashes work on Windows. The entry `_about` only explains the others and may stay or go. `build.local.json` is ignored by git.
2. Run `python build.py` (or `python build.py --quiet`).
3. The mod is `out/ysm_ar-0.2.7.jar`; `out/HOOKS.md` lists its hooks.

The script first checks that `src/main/resources/ysm_ar/native/ysm.dll` is the expected file (size and SHA-256). It then compiles the bindings under `src/main/java/com/elfmcys` against JOML, fastutil, LWJGL, the Log4j API and Netty alone, and after that the package `ysmar` against those classes and the game. Then it runs `ysmar.hooks.HookExport` on the compiled classes: it writes the hooks manifest `META-INF/hooks/ysm_ar.json` (every class, field and method of Accelerated Rendering the code refers to, the hooks on Yes Steve Model from `HookTable`, the two vanilla methods the mixins inject into, and the builds this version was checked with as records from `build.py`), which goes into the jar, and `out/HOOKS.md` from it.

The script reads its inputs and writes only into `out/` and `work/` of this folder. Keep the repository in a folder whose path has ASCII characters only: javac is handed the list of sources in a file, which it reads in the platform code page.

## Reproducing The Released Jar

`ysm_ar-0.2.7.jar` (5,184,112 bytes, SHA-256 `7db38b79e5758fc9f76d85112907e1e0b802e6a637eec259dfb678226c57e51d`) was built from these sources with javac 21.0.11 against NeoForge 21.1.227 and Accelerated Rendering 1.0.14-1.21.1-alpha. With the same inputs `build.py` produces the same 259 files byte for byte, the jar manifest and the hooks manifest included; the jar file itself differs, because every entry carries the time it was written.

Against the released jar of 0.2.6 it has 12 entries more (`META-INF/hooks/ysm_ar.json`, the ten classes of `ysmar/hooks` and `takeover/YsmHandles$Attachments`) and one less (`takeover/YsmBuild`), and 14 entries differ: the manifest, `META-INF/neoforge.mods.toml`, `META-INF/licenses/README.txt` and the classes `YsmAr`, `YsmArConfig`, `YsmArSubmitter`, `client/ClientSetup` (by the version text alone), `takeover/ModFileBuiltins`, `takeover/Takeover` with two of its inner classes, `takeover/TakeoverMixinPlugin` and `takeover/YsmHandles` with one inner class; the native library is the same file.

`.gitattributes` stores everything under `src/main` byte for byte. The bindings and the licence texts keep the line endings they came with, which is CRLF for most of them, and the released jar holds the licence texts in exactly that form.

## The Bindings

The 38 sources under `src/main/java/com/elfmcys/ysm` are the Java bindings of the native library, taken from the Yes Steve Model source tree (https://github.com/YesSteveModel), commit `74c53b58b2f9`, Apache License 2.0. 26 files are unchanged. 11 files are modified copies; each says so in its first two lines, and `src/main/resources/META-INF/licenses/wrapper-edits.diff` is the complete difference to the originals. One file, `natives/legacy/LegacyImport.java`, is not from that tree and says so. The package names are kept because the native library binds its methods to these class names.

## The Native Library

`src/main/resources/ysm_ar/native/ysm.dll` (12,110,336 bytes, SHA-256 `41b9bbca51ab41befba610188270cf812d7bd3b6510129ab03897d8dca175a33`) is the official open-source Yes Steve Model native library for Windows x64 (https://github.com/YesSteveModel/YesSteveModel-Native, Apache License 2.0), built from commit `e9ac1624` with the changes in `src/main/resources/META-INF/licenses/native-local-fixes.patch`. That patch is the complete difference to the originals, 7 files:

- five build fixes for the MSVC compiler, which change no behaviour;
- one change of behaviour in the legacy importer, switched by the build option `YSM_AR_TOLERATE_INVALID_SOUND` (on in this build): a sound stream that fails its Ogg validation is left out instead of the whole model being refused, the way the unchanged importer already leaves out sounds of an unknown family.

It was built with Microsoft Visual C++ 19.44 (toolset 14.44, x64, Release, static runtime), CMake 4.3.2, Ninja 1.12.1, NASM 2.16.03 and Conan 2.29.1 by the two documented commands of that source tree, `bootstrap.cmd setup` and `bootstrap.cmd build native`, with all 29 dependency packages built from their sources in the same run. The source tree and the package cache lay on a drive root of their own, so the source file names the compiler puts into the library start with that neutral root; `src/main/resources/META-INF/licenses/README.txt` names it.

To rebuild it: check out that commit, apply the patch, run the two commands. A rebuild does not give the same bytes, so `NATIVE_SIZE` and `NATIVE_SHA256` in `build.py` and the numbers in the licence `README.txt` have to follow the new file. The third-party components of the library are listed in `src/main/resources/META-INF/licenses/THIRD_PARTY_LICENSES.md`, and their licence texts are in `third-party/` next to it; [THIRD-PARTY.md](THIRD-PARTY.md) says where each text is from.

## Tests

The offline test suite is not part of this repository.
