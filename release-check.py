"""The checks behind release-check.sh that need no game: everything that can be left out by accident.

Usage:
  python release-check.py static
  python release-check.py results <all results file> <oldest versions results file>
  python release-check.py played <all or a line like 1.20.x> <results file of the finished jars> ...
  python release-check.py jars <Builds folder> <unix time the build started>

Prints one line per problem and exits with 1 if there is any.
"""
import json
import re
import sys
import time
import io
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent
# What this project is: the same script runs the gate for Ragdoll Deaths, Ragdoll Stuff and Frostfleee Library Modules.
NAME = "Ragdoll Stuff"
PACKAGE = "com/frostfleee/ragdollstuff"
MOD_ID = "ragdollstuff"
# The mixin list (in src/main/resources), or None for a project without mixins of its own.
MIXINS = None
# The settings screen and the class holding the settings it shows, or None.
SETTINGS = ('src/main/java/com/frostfleee/ragdollstuff/client/StuffSettings.java', 'src/main/java/com/frostfleee/ragdollstuff/StuffConfig.java')
# Whether every jar carries the library inside it.
NESTS_LIBRARY = True
LOADERS = {"fabric": "Fabric", "quilt": "Quilt", "neoforge": "NeoForge", "forge": "Forge"}
BANDS = ["mc1_20_0", "mc1_20_2", "mc1_20_3", "mc1_20_5", "mc1_21_0", "mc1_21_2", "mc1_21_5", "mc1_21_9", "mc1_21_11", "mc26_1", "mc26_2", "mc26_4"]
# 1.20 to 1.21.1 swap these entries of the mixin list while building (see the processResources filters).
SWAPPED_ON_1_21_0 = {"EntityRendererMixin": ["ModelBakeMixin", "ModelRootMixin", "AgeableListModelAccessor", "CubeAccessor", "SlimeSquishMixin"],
                     "LivingEntityRendererAccessor": ["LivingEntityRendererFlipAccessor"], "EntityRenderStateMixin": []}

problems = []


def problem(text):
    problems.append(text)
    print("PROBLEM:", text)


def read(name):
    return (ROOT / name).read_bytes().decode("utf-8").replace("\r\n", "\n")


def properties(name):
    return dict(line.split("=", 1) for line in read(name).splitlines() if "=" in line and not line.startswith("#"))


def version():
    return properties("gradle.properties")["mod_version"]


# The library holds the table of Fabric API builds the Fabric and Quilt jars carry modules from.
LIBRARY_ROOT = ROOT if NAME == "Frostfleee Library Modules" else ROOT.parent / "Frostfleee Library Modules"


def fabric_api_groups():
    """The game versions of each jar group in nested-fabric-api.properties."""
    groups = []
    for line in (LIBRARY_ROOT / "nested-fabric-api.properties").read_text(encoding="utf-8").splitlines():
        if "=" in line and not line.startswith("#"):
            groups.append({entry.strip().split("@")[0] for entry in line.split("=", 1)[1].split(",")})
    return groups


LINES = ("1.20.x", "1.21.x", "26.x")


def number(game):
    return tuple(int(n) for n in re.findall(r"\d+", game))


def oldest(label):
    """1.21.2-1.21.4 -> 1.21.2, 26.1.x -> 26.1"""
    return label.split("-")[0].replace(".x", "")


def line_of(label):
    """The jar a group of game versions is in."""
    return next((line for line in LINES if oldest(label).startswith(line[:-2])), "26.x")


def package_of(label):
    """The package a group's classes have in the merged jar (merge/merge-jars.py)."""
    return "v" + oldest(label).replace(".", "_")


def band_of(label):
    """The src folder a group is built from: the newest that is not newer than it."""
    def full(game):
        return (number(game) + (0, 0))[:3]  # 1.21 is 1.21.0
    return max((b for b in BANDS if full(b[2:].replace("_", ".")) <= full(oldest(label))), key=lambda b: full(b[2:].replace("_", ".")))


def games_of(label):
    """Every game version in a group."""
    known = set().union(*fabric_api_groups())
    if label.endswith(".x"):
        return {g for g in known if number(g)[:2] == number(oldest(label))}
    first, last = number(label.split("-")[0]), number(label.split("-")[-1])
    return {g for g in known if first <= number(g) <= last}


def played_games():
    """The games the finished jars are played on (jartest/games.txt): (loader, game version)."""
    lines = (LIBRARY_ROOT / "jartest/games.txt").read_text(encoding="utf-8").splitlines()
    return {tuple(line.split()[:2]) for line in lines if line.strip() and not line.startswith("#")}


def played(*runs):
    """Every game of jartest/games.txt for a line (or all) ran with the finished jars, and passed. runs: line, file, line, file..."""
    for line_wanted, path in zip(runs[::2], runs[1::2]):
        seen = {}
        for line in Path(path).read_text(encoding="utf-8", errors="replace").splitlines():
            m = re.match(r"(\w+) (\S+): (.*)", line)
            if m:
                seen[(m[1], m[2])] = m[3]
        wanted = {g for g in played_games() if line_wanted in ("all", line_of(g[1]))}
        if not wanted:
            problem(f"{Path(path).stem}: no games of {line_wanted} in jartest/games.txt")
        for loader, game in sorted(wanted):
            result = seen.get((loader, game))
            if result is None:
                problem(f"{Path(path).stem}: the finished jars did not run on {loader} {game}")
            elif not result.startswith("RESULT PASS") or "problems []" not in result:
                problem(f"{Path(path).stem}: the finished jars on {loader} {game}: {result[:300]}")


def build_groups():
    """Every jar build-all.sh makes, as (loader, label)."""
    groups = set()
    for line in read("build-all.sh").splitlines():
        line = line.strip()
        m = re.match(r"(?:legacy_)?fabric_like \$loader \$name (\S+) ", line)
        if m:
            groups |= {("fabric", m[1]), ("quilt", m[1])}
        m = re.match(r"(?:legacy_)?fabric_like (fabric|quilt) \S+ (\S+) ", line)
        if m:
            groups.add((m[1], m[2]))
        m = re.match(r"(?:legacy_)?(neoforge|forge)(?:_120)? (\S+) ", line)
        if m:
            groups.add((m[1], m[2]))
    # NeoForge for 1.20.1 takes Forge's group (merge/groups.sh).
    if ("forge", "1.20-1.20.1") in groups:
        groups.add(("neoforge", "1.20.1"))
    return groups


def test_groups():
    """Every run selftest-all.sh makes: (normal runs, runs on the oldest version of a group)."""
    normal, edges = set(), set()
    for line in read("selftest-all.sh").splitlines():
        m = re.match(r"\s*run (\$loader|fabric|quilt|neoforge|forge) (\S+) ", line)
        if not m:
            continue
        loaders = ["fabric", "quilt"] if m[1] == "$loader" else [m[1]]
        (edges if m[2].endswith("-edge") else normal).update((loader, m[2]) for loader in loaders)
    return normal, edges


def mixins():
    return json.loads(read("src/main/resources/" + MIXINS))["client"] if MIXINS else []


def mixins_for(band):
    names = []
    for name in mixins():
        if band.startswith("mc1_20") and name == "CubeFacesMixin":
            names.append("CubeFacesFloatsMixin")
        elif band in ("mc1_20_0", "mc1_20_2", "mc1_20_3") and name == "WolfCollarBurnMixin":
            continue
        elif (band == "mc1_21_0" or band.startswith("mc1_20")) and name in SWAPPED_ON_1_21_0:
            names += SWAPPED_ON_1_21_0[name]
        else:
            names.append(name)
    return names


def static():
    v = version()
    for name in ("legacy/gradle.properties", "neoforge/gradle.properties", "forge/gradle.properties"):
        if properties(name).get("mod_version") != v:
            problem(f"{name} does not say version {v}")
    if f"## {v}\n" not in read("CHANGELOG.md"):
        problem(f"CHANGELOG.md has no section for {v}")
    if f"{NAME} v{v}" not in read("README.md"):
        problem(f"README.md does not name the {v} jars")
    for name in ("README.md",):
        for old in set(re.findall(re.escape(NAME) + r" v(\d+\.\d+\.\d+)", read(name))) - {v}:
            problem(f"{name} still names version {old}")
    modrinth = ROOT / "MODRINTH.md"
    if modrinth.exists():
        for old in set(re.findall(re.escape(NAME) + r" (\d+\.\d+\.\d+)", read("MODRINTH.md"))) - {v}:
            problem(f"MODRINTH.md still names version {old}")
    if f"New in {v}" not in read("TESTING.md"):
        problem(f"TESTING.md has no section for what is new in {v}")

    # Every jar has a test run, and every test run a jar.
    builds = build_groups()
    normal, edges = test_groups()
    # 1.20.x has no runs from the source: every game version plays the finished jars instead. The other groups do both.
    games = played_games()
    for loader, label in sorted(builds):
        if line_of(label) != "1.20.x":
            if (loader, label) not in normal:
                problem(f"no self-test run for the jar {(loader, label)}")
            if not any((loader, game) in games for game in games_of(label)):
                problem(f"jartest/games.txt does not play the finished {loader} jar on any version of {label}")
        else:
            for game in sorted(games_of(label)):
                if (loader, game) not in games:
                    problem(f"jartest/games.txt does not play the finished {loader} jar on {game}")
    # An "-alone" run (without Ragdoll Deaths) tests the same jar as its group: that jar must exist.
    alone = {g for g in normal if g[1].endswith("-alone")}
    for group in sorted(alone):
        if (group[0], group[1][: -len("-alone")]) not in builds:
            problem(f"self-test run {group} has no jar")
    for group in sorted(normal - alone - builds):
        problem(f"self-test run {group} has no jar")
    if len(builds) < 48:
        problem(f"only {len(builds)} jars in build-all.sh")
    if not edges:
        problem("no oldest-version runs in selftest-all.sh")

    # Every mixin in the list exists for every game version, and none is forgotten in the list.
    main = ROOT / "src/main/java" / PACKAGE / "mixin"
    for band in BANDS if MIXINS else []:
        own = ROOT / "src" / band / "java" / PACKAGE / "mixin"
        listed = mixins_for(band)
        for name in listed:
            if not (main / f"{name}.java").exists() and not (own / f"{name}.java").exists():
                problem(f"{band}: the mixin list names {name}, which does not exist")
        for file in own.glob("*.java"):
            if file.stem not in listed:
                problem(f"{band}: {file.stem} is not in the mixin list")

    # Every setting has its name and tooltip, in every language.
    lang = ROOT / "src/main/resources/assets" / MOD_ID / "lang"
    tables = {}
    for file in lang.glob("*.json"):
        try:
            tables[file.stem] = json.loads(file.read_bytes().decode("utf-8"))
        except ValueError as error:
            problem(f"{file.name} is not valid JSON: {error}")
    english = tables.get("en_us", {})
    for name, table in tables.items():
        for key in sorted(set(english) - set(table)):
            problem(f"{name}.json lacks {key}")
        for key in sorted(set(table) - set(english)):
            problem(f"{name}.json has {key}, which en_us.json does not")
    if SETTINGS:
        screen = read(SETTINGS[0])
        fields = read(SETTINGS[1])
        for setting in set(re.findall(r'(?:toggle|slider|percent)\("(\w+)"', screen)):
            for key in (f"{MOD_ID}.config.{setting}", f"{MOD_ID}.config.{setting}.tooltip"):
                if key not in english:
                    problem(f"en_us.json lacks {key}")
            if not re.search(rf"\b{setting}\s*=", fields):
                problem(f"the settings screen shows {setting}, which the settings class does not have")


def results(all_file, edge_file):
    normal, edges = test_groups()
    for path, wanted in ((all_file, normal), (edge_file, edges)):
        seen = {}
        for line in Path(path).read_text(encoding="utf-8", errors="replace").splitlines():
            m = re.match(r"(\w+) (\S+): (.*)", line)
            if m:
                seen[(m[1], m[2])] = m[3]
        for group in sorted(wanted):
            result = seen.get(group)
            if result is None:
                problem(f"{group[0]} {group[1]}: did not run")
            elif not result.startswith("RESULT PASS"):
                problem(f"{group[0]} {group[1]}: {result[:300]}")


# The Fabric Loader version Quilt Loader passes itself off as (its quilt.mod.json "provides"), 0.30.2 and 0.31.0-beta.6.
QUILT_FABRIC_LOADER = (0, 19, 5)


def quilt_can_load(need):
    """Whether a Fabric Loader requirement (like ">=0.19.3") is met by the version Quilt Loader provides."""
    for part in (need if isinstance(need, list) else [need]):
        for term in str(part).split():
            if term.startswith(">="):
                wanted = tuple(int(n) for n in term[2:].split("-")[0].split(".") if n.isdigit())
                if wanted > QUILT_FABRIC_LOADER:
                    return False
    return True


def check_fabric_api(jar_name, loader, jar, names, labels):
    """A Fabric or Quilt jar needs no Fabric API: it (or the library in it) carries the modules for each of its game
    versions (see the library's nested-fabric-api.gradle), the resource loader among them, every one listed and there."""
    meta_name = "fabric.mod.json" if loader == "fabric" else "quilt.mod.json"
    own = json.loads(jar.read(meta_name))
    depends = own.get("depends", {}) if loader == "fabric" else own["quilt_loader"].get("depends", [])
    if "fabric-api" in [d.get("id") if isinstance(d, dict) else d for d in depends]:
        problem(f"{jar_name} still asks for Fabric API")
    inner, where = jar, jar_name
    if NESTS_LIBRARY:
        nested = "META-INF/jars/frostfleee-library-modules.jar"
        if nested not in names:
            return
        inner, where = zipfile.ZipFile(io.BytesIO(jar.read(nested))), jar_name + " (its library)"
    meta = json.loads(inner.read(meta_name))
    listed = [j["file"] for j in meta.get("jars", [])] if loader == "fabric" else meta["quilt_loader"].get("jars", [])
    inner_names = set(inner.namelist())
    modules = {}
    for entry in listed:
        if not entry.startswith("META-INF/jars/fabric-"):
            continue
        if entry not in inner_names:
            problem(f"{where} lists {entry}, which is not in it")
            continue
        with zipfile.ZipFile(io.BytesIO(inner.read(entry))) as module:
            info = json.loads(module.read("fabric.mod.json"))
        games = info.get("depends", {}).get("minecraft", [])
        if loader == "quilt" and not quilt_can_load(info.get("depends", {}).get("fabricloader", "*")):
            problem(f"{where}: {entry} needs Fabric Loader {info['depends']['fabricloader']}, more than Quilt Loader "
                    f"passes itself off as ({'.'.join(map(str, QUILT_FABRIC_LOADER))}), so it does not load on Quilt")
        modules.setdefault(info["id"], set()).update([games] if isinstance(games, str) else games)
    if not modules:
        problem(f"{where} carries no Fabric API modules")
        return
    if not {"fabric-resource-loader-v0", "fabric-resource-loader-v1"} & modules.keys():
        problem(f"{where} lacks Fabric API's resource loader (no textures or translations of its own without it)")
    covered = set().union(*modules.values())
    wanted = set().union(*(games_of(label) for label in labels))
    if covered != wanted:
        problem(f"{where}: its Fabric API modules are for {sorted(covered)}, not {sorted(wanted)}")
    # What every game version needs (a module another one needs only on some versions, like 26.3's screen API, may vary).
    loaders = [m for m in ("fabric-resource-loader-v0", "fabric-resource-loader-v1") if m in modules]
    for module in ["fabric-api-base", "fabric-lifecycle-events-v1"] + loaders[:1]:
        if modules.get(module, set()) != covered:
            problem(f"{where}: {module} is carried for {sorted(modules.get(module, set()))} of {sorted(covered)}")


def manifest_value(jar, key):
    text = jar.read("META-INF/MANIFEST.MF").decode("utf-8").replace("\r\n", "\n").replace("\n ", "")
    m = re.search(rf"^{key}: (.+)$", text, re.M)
    return m[1] if m else ""


def check_groups(path, jar, package, labels, mixins_too):
    """A merged jar has every group's classes, made for a Java its games run on, and its mixins."""
    names = jar.namelist()
    packages = {m[1] for m in (re.match(rf"{package}/(v\d+(?:_\d+)+)/", n) for n in names) if m}
    for label in labels:
        # The part a game runs is the newest that is not newer than it. The library has one for two of Ragdoll Stuff's.
        part = max((p for p in packages if number(p) <= number(oldest(label))), key=number, default=package_of(label))
        if package == PACKAGE and part != package_of(label):
            problem(f"{path.name}: no part of its own for {label}")
        own = [n for n in names if n.startswith(f"{package}/{part}/") and n.endswith(".class")]
        if not own:
            problem(f"{path.name}: nothing in it for {label} ({package})")
        # Up to 1.20.4 the game runs on Java 17 (class version 61), then on 21 (65) until 26.1.
        newest = 61 if number(oldest(label)) < (1, 20, 5) else 65 if number(oldest(label)) < (26,) else 69
        late = [n for n in own if jar.read(n)[7] > newest]
        if late:
            problem(f"{path.name}: {len(late)} classes for {label} need a newer Java than the game has, like {late[0]}")
        for mixin in mixins_for(band_of(label)) if mixins_too else []:
            if f"{package}/{part}/mixin/{mixin}.class" not in own:
                problem(f"{path.name}: its part for {label} lacks the mixin {mixin}")


def jars(folder, started):
    v = version()
    folder = Path(folder)
    lines = {}
    for loader, label in build_groups():
        lines.setdefault((loader, line_of(label)), []).append(label)
    for (loader, line), labels in sorted(lines.items()):
        name = LOADERS[loader]
        path = folder / name / v / f"{NAME} v{v} - {name} {line}.jar"
        if not path.exists():
            problem(f"missing jar: {path.name}")
            continue
        if path.stat().st_mtime < started:
            problem(f"not rebuilt by this check: {path.name}")
        with zipfile.ZipFile(path) as jar:
            names = set(jar.namelist())
            check_groups(path, jar, PACKAGE, labels, bool(MIXINS))
            if loader in ("fabric", "quilt"):
                check_fabric_api(path.name, loader, jar, names, labels)
            meta = [n for n in ("fabric.mod.json", "quilt.mod.json", "META-INF/mods.toml", "META-INF/neoforge.mods.toml") if n in names]
            if not meta or not any(v.encode() in jar.read(n) for n in meta):
                problem(f"{path.name} does not say version {v} in its mod information")
            library, library_names = jar, names
            if NESTS_LIBRARY:
                nested = "META-INF/jars/frostfleee-library-modules.jar" if loader in ("fabric", "quilt") else "META-INF/jarjar/frostfleee-library-modules.jar"
                if nested not in names:
                    problem(f"{path.name} does not carry the library ({nested})")
                    continue
                if loader not in ("fabric", "quilt") and "META-INF/jarjar/metadata.json" not in names:
                    problem(f"{path.name} carries the library without META-INF/jarjar/metadata.json")
                elif loader in ("fabric", "quilt"):
                    listed = jar.read("fabric.mod.json" if loader == "fabric" else "quilt.mod.json").decode("utf-8")
                    if "frostfleee-library-modules.jar" not in listed:
                        problem(f"{path.name} carries the library but its mod information does not list it")
                library = zipfile.ZipFile(io.BytesIO(jar.read(nested)))
                library_names = set(library.namelist())
                check_groups(path, library, "com/frostfleee/lib", labels, False)
                # Forge 1.20.3 and 26 go by the manifest of the outer jar (library_configs in merge-jars.py).
                if loader == "forge" and line in ("1.20.x", "26.x"):
                    own = manifest_value(jar, "MixinConfigs").split(",")
                    extras = ["mixinextras.init.mixins.json"] if line == "1.20.x" else []
                    for config in manifest_value(library, "MixinConfigs").split(",") + extras:
                        if config not in own:
                            problem(f"{path.name}: its manifest lacks the library's {config}, which Forge needs there")
            # NeoForge has MixinExtras itself from 1.20.2, and does not start with a second one.
            if loader == "neoforge" and any("mixinextras" in n.lower() and n.endswith(".jar") for n in names | library_names):
                problem(f"{path.name} carries MixinExtras, which NeoForge has itself")
    for loader, name in LOADERS.items():
        expected = sum(1 for other, _ in lines if other == loader)
        if expected != len(LINES):
            problem(f"{name}: build-all.sh makes {expected} jars, not one for each of {', '.join(LINES)}")
        found = len(list((folder / name / v).glob("*.jar")))
        if found != expected:
            problem(f"{name}: {found} jars in the {v} folder, expected {expected}")


if __name__ == "__main__":
    command = sys.argv[1]
    if command == "static":
        static()
    elif command == "results":
        results(sys.argv[2], sys.argv[3])
    elif command == "played":
        played(*sys.argv[2:])
    elif command == "jars":
        jars(sys.argv[2], float(sys.argv[3]))
    else:
        raise SystemExit(__doc__)
    print(f"{command}: {'OK' if not problems else str(len(problems)) + ' problem(s)'} ({time.strftime('%H:%M:%S')})")
    sys.exit(1 if problems else 0)
