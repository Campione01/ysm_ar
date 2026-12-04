#!/usr/bin/env python3
"""Builds ysm_ar without Gradle: plain `javac --release 21` and `jar`.

    python build.py            compile and package out/ysm_ar-<version>.jar, print its listing
    python build.py --quiet    same, without the listing

NeoForge 1.21.1 runs Mojang names, so the classes are used as compiled: no remapping.
Where the JDK and the jars to compile against are is read from build.local.json: build.example.json lists the
entries, BUILDING.md says where each file comes from. Nothing outside this folder is written. Inputs are only
read; the two jars that are given by path are copied into work/lib first, because the JDK tools cannot open a
path with characters outside the platform code page. After compiling, the hooks manifest META-INF/hooks/ysm_ar.json
is written from the compiled classes by running ysmar.hooks.HookExport (java of the same JDK) and packed into the
jar; out/HOOKS.md is the same list for people.
"""
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

MOD_ID = "ysm_ar"
VERSION = "0.2.7"

ROOT = Path(__file__).resolve().parent
SRC = ROOT / "src" / "main" / "java"
RESOURCES = ROOT / "src" / "main" / "resources"
OUT = ROOT / "out"
CLASSES = OUT / "classes"
JAR = OUT / f"{MOD_ID}-{VERSION}.jar"
LIB_CACHE = ROOT / "work" / "lib"

SETTINGS_FILE = ROOT / "build.local.json"
SETTINGS_KEYS = ("jdk_home", "minecraft_libraries", "version_json", "neoforge_merged_jar", "accelerated_rendering_jar")

NATIVE_RESOURCE = "ysm_ar/native/ysm.dll"
NATIVE_SHA256 = "41b9bbca51ab41befba610188270cf812d7bd3b6510129ab03897d8dca175a33"
NATIVE_SIZE = 12110336

# The builds of the hosts this version was checked with. They are records in the hooks manifest, not a lock: the mod
# checks its hooks (META-INF/hooks/ysm_ar.json), not versions.
VERIFIED_DATE = "2026-12-03"
VERIFIED = {
    "acceleratedrendering": [{"version": f"{version}-1.21.1-alpha", "jar": f"acceleratedrendering-{version}-1.21.1-alpha.jar", "sha256": digest,
                              "date": VERIFIED_DATE}
                             for version, digest in (("1.0.14", "f567f7a88c241e5e4266ee1804bd89e31f4fd6faf31745ed14f4a0a0a0e199cc"),
                                                     ("1.0.16", "e53215b3757c5327d065b365fe0a6596337bc7274bf186b74d9acde511733cf6"),
                                                     ("1.0.17", "37af73b3cd3c55198a7c98d7df45df599c1fa186b8ca996eab12a2c5ca163d7d"))],
    "yes_steve_model": [{"version": "2.6.5-neoforge+mc1.21.1", "jar": "ysm-2.6.5-neoforge+mc1.21.1-release.jar",
                         "sha256": "b285c73d4ec010d9a9be3c53c1bee890cf269645be5f1bcf1c27a2e8e82807cb", "date": VERIFIED_DATE}],
    "minecraft": [{"version": "1.21.1+neoforge-21.1.268", "jar": "neoforge-21.1.268-client.jar",
                   "sha256": "374997701b28d3c9374d5dd5fa8bdd96e4143a6786ccba660246b4451a0be23d", "date": VERIFIED_DATE}],
}
# The hooks manifest (schema 1) and its readable form, written by ysmar.hooks.HookExport from the compiled classes.
GENERATED = OUT / "generated"
HOOKS_MANIFEST = GENERATED / "META-INF" / "hooks" / f"{MOD_ID}.json"
HOOKS_MD = OUT / "HOOKS.md"

_settings = None


def fail(message):
    sys.exit(f"build.py: {message}")


def settings():
    """The entries of build.local.json. A path in it is absolute or relative to this folder."""
    global _settings
    if _settings is None:
        if not SETTINGS_FILE.is_file():
            fail(f"{SETTINGS_FILE.name} is missing: copy build.example.json to that name and enter your paths (see BUILDING.md)")
        try:
            values = json.loads(SETTINGS_FILE.read_text(encoding="utf-8"))
        except ValueError as error:
            fail(f"{SETTINGS_FILE.name} is not valid JSON: {error}")
        if not isinstance(values, dict):
            fail(f"{SETTINGS_FILE.name} has to hold one JSON object")
        missing = [key for key in SETTINGS_KEYS if not values.get(key)]
        if missing:
            fail(f"{SETTINGS_FILE.name} has no value for: {', '.join(missing)}")
        _settings = values
    return _settings


def setting(key):
    return ROOT / settings()[key]


def version_manifests():
    """One file, or several when the launcher keeps the libraries of the game in more than one manifest."""
    value = settings()["version_json"]
    return [ROOT / name for name in ([value] if isinstance(value, str) else value)]


def tool(name):
    path = setting("jdk_home") / "bin" / (name + (".exe" if os.name == "nt" else ""))
    if not path.is_file():
        fail(f"{path} not found: jdk_home has to be the home folder of a JDK 21 or newer")
    return str(path)


def run(command, **kwargs):
    result = subprocess.run(command, text=True, capture_output=True, encoding="utf-8", errors="replace", **kwargs)
    return result.returncode, (result.stdout + result.stderr).strip()


def cached_copy(source, name=None):
    """Copies a file into work/lib (once, refreshed when it changes) and returns the copy."""
    target = LIB_CACHE / (name or source.name)
    if not source.is_file():
        if target.is_file():
            return target
        fail(f"missing input: {source}")
    stat = source.stat()
    if not target.is_file() or target.stat().st_size != stat.st_size or target.stat().st_mtime < stat.st_mtime:
        LIB_CACHE.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, target)
    return target


def merged_jar():
    return cached_copy(setting("neoforge_merged_jar"))


def ar_jar():
    return cached_copy(setting("accelerated_rendering_jar"))


def game_libraries():
    """The library jars of the game, as its version manifest lists them (Windows x64 natives only)."""
    libraries = setting("minecraft_libraries")
    jars = []
    for manifest_file in version_manifests():
        if not manifest_file.is_file():
            fail(f"missing input: {manifest_file}")
        manifest = json.loads(manifest_file.read_text(encoding="utf-8"))
        for library in manifest["libraries"]:
            parts = library["name"].split(":")
            group, artifact, version = parts[:3]
            classifier = parts[3] if len(parts) > 3 else None
            if classifier is not None and classifier not in ("api", "natives-windows"):
                continue
            if group == "ca.weblite":
                continue
            name = f"{artifact}-{version}" + (f"-{classifier}" if classifier else "") + ".jar"
            jar = libraries / group.replace(".", "/") / artifact / version / name
            if not jar.is_file():
                fail(f"missing library: {jar}")
            if jar not in jars:
                jars.append(jar)
    return jars


def library(pattern):
    """The one library jar whose file name matches the regular expression."""
    found = [jar for jar in game_libraries() if re.fullmatch(pattern, jar.name)]
    if len(found) != 1:
        fail(f"{len(found)} libraries match {pattern} in the version manifest, expected one")
    return found[0]


def plain_libraries():
    """What the bindings of the native library need: they are compiled against these alone, without the game."""
    return [library(pattern) for pattern in (r"joml-[\d.]+\.jar", r"fastutil-[\d.]+\.jar", r"lwjgl-[\d.]+\.jar",
                                             r"lwjgl-[\d.]+-natives-windows\.jar", r"log4j-api-[\d.]+\.jar",
                                             r"netty-buffer-[\w.]+\.jar", r"netty-common-[\w.]+\.jar")]


def classpath():
    return [merged_jar(), ar_jar()] + game_libraries()


def javac(sources, out_dir, jars, lint="-Xlint:all"):
    """javac --release 21 into a fresh out_dir. Stops on errors, returns the number of warnings."""
    if out_dir.exists():
        shutil.rmtree(out_dir)
    out_dir.mkdir(parents=True)
    listing = out_dir.with_name(out_dir.name + "-sources.txt")
    listing.write_text("".join(f'"{source.as_posix()}"\n' for source in sources), encoding="utf-8", newline="\n")
    classpath_file = out_dir.with_name(out_dir.name + "-classpath.txt")
    joined = os.pathsep.join(str(jar) for jar in jars).replace("\\", "/")
    classpath_file.write_text(f'-cp "{joined}"\n', encoding="utf-8", newline="\n")
    command = [tool("javac"), "--release", "21", "-encoding", "UTF-8", "-proc:none", "-g", lint,
               "-d", str(out_dir), f"@{classpath_file}", f"@{listing}"]
    code, output = run(command)
    if output:
        print(output)
    if code != 0:
        fail(f"javac failed with exit code {code}")
    return len(re.findall(r"^(?:.*: )?warning: ", output, re.M))


def compile_sources(source_root=SRC, out_dir=CLASSES):
    """The copy of the official bindings is compiled as it is; lint output is asked for our own package only."""
    wrapper = sorted((source_root / "com").rglob("*.java"))
    own = sorted((source_root / "ysmar").rglob("*.java"))
    if not wrapper or not own:
        fail(f"no sources under {source_root}")
    wrapper_out = out_dir.with_name(out_dir.name + "-wrapper")
    javac(wrapper, wrapper_out, plain_libraries(), "-Xlint:none")
    warnings = javac(own, out_dir, [wrapper_out] + classpath(), "-Xlint:all,-classfile,-processing")
    shutil.copytree(wrapper_out, out_dir, dirs_exist_ok=True)
    classes = sorted(out_dir.rglob("*.class"))
    print(f"javac --release 21: {len(wrapper)} wrapper + {len(own)} own sources -> {len(classes)} classes, 0 errors, "
          f"{warnings} warnings in our own package")
    return classes


def check_native():
    native = RESOURCES / NATIVE_RESOURCE
    if not native.is_file():
        fail(f"missing native library: {native}")
    data = native.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    if len(data) != NATIVE_SIZE or digest != NATIVE_SHA256:
        fail(f"{native} is not the expected build ({len(data)} bytes, sha256 {digest})")
    print(f"native library: {NATIVE_RESOURCE}, {len(data)} bytes, sha256 {digest[:12]}...")


def hook_libraries():
    """What HookExport needs besides the classes: ASM and the JSON library of the game."""
    return [library(r"asm-9[\d.]*\.jar"), library(r"asm-tree-9[\d.]*\.jar"), library(r"gson-2\.10[\d.]*\.jar")]


def export_hooks():
    """Writes the hooks manifest from the compiled classes (ysmar.hooks.HookExport) and returns its text."""
    HOOKS_MANIFEST.parent.mkdir(parents=True, exist_ok=True)
    records = OUT / "hooks-verified.json"
    records.write_text(json.dumps(VERIFIED, indent=2) + "\n", encoding="utf-8", newline="\n")
    joined = os.pathsep.join(str(path) for path in [CLASSES] + hook_libraries())
    code, output = run([tool("java"), "-Xmx256m", "-cp", joined, "ysmar.hooks.HookExport", str(CLASSES), VERSION, str(records), str(HOOKS_MANIFEST)])
    if code != 0:
        fail(f"HookExport failed with exit code {code}: {output}")
    return HOOKS_MANIFEST.read_text(encoding="utf-8")


def hooks_markdown(manifest_text):
    """HOOKS.md: the manifest for people, one table per host."""
    manifest = json.loads(manifest_text)
    lines = [f"# Hooks of {manifest['addon']} {manifest['addonVersion']}", "",
             f"Generated by build.py from META-INF/hooks/{manifest['addon']}.json (schema {manifest['schema']}), which is in the jar. "
             "The mod is not tied to versions of its hosts: before first use it checks these hooks; a branch whose hook is "
             "missing stays off, and the log says so in one line per hook:",
             "", f"    [{manifest['addon']}] hook unavailable: <branch> -> <class>#<name><desc> (<what is missing>)", "",
             "The verified builds are records of what this version was checked with, not a lock.", ""]
    for host in manifest["hosts"]:
        lines += [f"## {host['modId']}", "", "Verified:", ""]
        for record in host["verified"]:
            lines.append(f"- {record['version']}" + (f" ({record['jar']}, sha256 {record['sha256']})" if record["jar"] else "") + f", {record['date']}")
        branches = {}
        for hook in host["hooks"]:
            branches.setdefault(hook["branch"], []).append(hook)
        lines += ["", "| Branch | Kind | Class | Member | Descriptor | Access | Supertypes |", "| --- | --- | --- | --- | --- | --- | --- |"]
        for branch, hooks in branches.items():
            for hook in hooks:
                members = hook.get("members", [])
                member = hook.get("method") or ", ".join(f"{item['kind']} {item['name']}" for item in members)
                desc = hook.get("desc") or ("" if hook.get("method") else ", ".join(item["desc"] for item in members))
                access = ", ".join(flag for item in members for flag in item.get("access", []))
                supertypes = ", ".join(f"`{name}`" for name in hook.get("supertypes", []))
                lines.append(f"| {branch} | {hook['kind']} | `{hook['class']}` | {('`' + member + '`') if member else ''} | "
                             f"{('`' + desc + '`') if desc else ''} | {access} | {supertypes} |")
        lines.append("")
    return "\n".join(lines + HOOKS_NOTES)


HOOKS_NOTES = [
    "## What the run-time checks ask beyond this list", "",
    "- yes_steve_model, every member with access `public`: the class that declares it has to be public as well, as "
    "Class.getMethods and Members.method ask; schema 1 has no flag for the access of the declaring class.",
    "- yes_steve_model, `c_` and `e_` `()F` of `com/elfmcys/yesstevemodel/OoO0oo0o0o0oOoo0oOOO0Ooo` (width and height "
    "scale): declared abstract in that class itself, as in 2.6.5; checked at run time and by the guard, not in the "
    "manifest, because schema 1 has no `abstract` access flag.",
    "- yes_steve_model attachment types (`yes_steve_model:animatable`, and `yes_steve_model:ysm_maid` while Touhou Little "
    "Maid is installed): looked up in the registry at run time; a static check of the jar sees no more than the id "
    "written in a class file (the pack's checker: OK with that witness, else UNVERIFIABLE_STATIC).", "",
    "## Not guarded", "",
    "- The status listing of mixins of other mods on the renderer classes of Yes Steve Model reads Mixin and FML "
    "internals (ClassInfo, IMixinInfo and others) and has no hooks: whatever goes wrong there is swallowed, the listing "
    "says \"unknown\" and nothing else changes.", "",
    "## Residual risks", "",
    "Members of Yes Steve Model are found by obfuscated name and descriptor. A later version that gives one of these "
    "names to another member of the same descriptor is not caught and would draw wrong instead of backing off:", "",
    "- `o00o00Oo0OO00oooO0OOo00o` `()V`, which marks the entity as drawn this frame, is one of two public `()V` methods "
    "of the animatable base.",
    "- `c_` and `e_` `()F` are two of three public `()F` methods of the animatable base; a swap of the two names would "
    "exchange width and height scale. The abstract check above only narrows the choice to the abstract ones.", ""]


def package():
    manifest = OUT / "MANIFEST.MF"
    manifest.write_text(
        "Manifest-Version: 1.0\n"
        f"Implementation-Title: {MOD_ID}\n"
        f"Implementation-Version: {VERSION}\n",
        encoding="utf-8", newline="\n")
    if JAR.exists():
        JAR.unlink()
    command = [tool("jar"), "--create", "--file", str(JAR), "--manifest", str(manifest),
               "-C", str(CLASSES), ".", "-C", str(RESOURCES), ".", "-C", str(GENERATED), "."]
    code, output = run(command)
    if output:
        print(output)
    if code != 0:
        fail(f"jar failed with exit code {code}")


def list_jar():
    with zipfile.ZipFile(JAR) as jar:
        names = [info for info in jar.infolist() if not info.is_dir()]
        print(f"{JAR} ({JAR.stat().st_size} bytes, {len(names)} files)")
        for info in names:
            print(f"  {info.file_size:8d}  {info.filename}")


def main():
    OUT.mkdir(exist_ok=True)
    code, version = run([tool("javac"), "-version"])
    print(version)
    check_native()
    compile_sources()
    if GENERATED.exists():
        shutil.rmtree(GENERATED)
    manifest_text = export_hooks()
    HOOKS_MD.write_text(hooks_markdown(manifest_text), encoding="utf-8", newline="\n")
    hosts = json.loads(manifest_text)["hosts"]
    print(f"hooks manifest: {HOOKS_MANIFEST.relative_to(GENERATED).as_posix()}, "
          + ", ".join(f"{host['modId']} {len(host['hooks'])}" for host in hosts) + f"; {HOOKS_MD.name}")
    package()
    if "--quiet" in sys.argv[1:]:
        print(JAR)
    else:
        list_jar()


if __name__ == "__main__":
    main()
