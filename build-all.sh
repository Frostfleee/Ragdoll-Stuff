#!/usr/bin/env bash
# Builds every release jar: one per loader and game-version group, into
# <Desktop>/Ragdoll Stuff/Builds/<Loader>/<mod version>/Ragdoll Stuff v<version> - <Loader> <versions>.jar.
# A whole patch line is labelled like 26.1.x; a span across minor versions like 26.2-26.3.
#
# A group shares one jar when the mod compiles to identical bytecode against each version in it and every mixin
# target exists in each; 26.1.x and 26.2-26.3 differ (see src/mc26_1 and src/mc26_2), and 1.21.x splits
# five ways (src/mc1_21_0, mc1_21_2, mc1_21_5, mc1_21_9, mc1_21_11), each a group of its own in the 1.21.x jar
# (26.4 has src/mc26_4, and no Quilt jar until Quilt Loader runs it). Forge
# also splits where its own event bus changed (1.21.6, and its events in 1.21.9) and where it started bundling MixinExtras (1.21.10).
# Every group is compiled on its own; merge/merge-jars.py packs them into three jars per loader: 1.20.x, 1.21.x and 26.x.
#
# Usage: ./build-all.sh [output folder]
set -euo pipefail
cd "$(dirname "$0")"

VERSION=$(grep '^mod_version=' gradle.properties | cut -d= -f2)
OUT=${1:-"$(powershell.exe -NoProfile -Command "[Environment]::GetFolderPath('Desktop')" | tr -d '[:cntrl:]')/Ragdoll Stuff/Builds"}
mkdir -p "$OUT"
# Frostfleee Library Modules: each jar is built against the library jar for the same loader and game versions, and
# carries it inside. Build the library first (its own build-all.sh).
LIBRARY_VERSION=$(grep '^library_version=' gradle.properties | cut -d= -f2)
LIBRARY="$(cygpath -u "$LOCALAPPDATA")/frostfleeelib-build/group-jars"
LIBRARY_MERGED="$(cygpath -u "$LOCALAPPDATA")/frostfleeelib-build/library-jars"
# The tool that merges the groups into three jars per loader is the library's too.
. "${LIBRARY_PROJECT:-../Frostfleee Library Modules}/merge/groups.sh"
libjar() { # libjar <Loader name> <version label>
	local label=$2
	# Ragdoll Stuff has a jar for 1.21.5 and one for 1.21.6-1.21.8; the library's jar covers both, except on Forge.
	if [ "$1" != Forge ] && { [ "$label" = 1.21.5 ] || [ "$label" = 1.21.6-1.21.8 ]; }; then label=1.21.5-1.21.8; fi
	# The same on NeoForge for 1.20.3 and 1.20.4.
	if [ "$1" = NeoForge ] && { [ "$label" = 1.20.3 ] || [ "$label" = 1.20.4 ]; }; then label=1.20.3-1.20.4; fi
	local jar="$LIBRARY/$1/$LIBRARY_VERSION/Frostfleee Library Modules v$LIBRARY_VERSION - $1 $label.jar"
	[ -f "$jar" ] || { echo "Missing the library jar: $jar (build Frostfleee Library Modules first)" >&2; exit 1; }
	echo "$jar"
}
# The NeoForge and Forge builds write outside OneDrive (see their build.gradle).
EXTERNAL="$(cygpath -u "$LOCALAPPDATA")/ragdollstuff-build"
# Each group's own jar, before its line is merged.
GROUPS_OUT="$EXTERNAL/group-jars"

# LINES_WANTED="1.20.x 1.21.x" and LOADERS="Fabric Forge" build only those jars (the others stay as they are).
wanted() { # wanted <Loader name> <version label>
	local line
	case $2 in 1.20*) line=1.20.x ;; 1.21*) line=1.21.x ;; *) line=26.x ;; esac
	[[ " ${LINES_WANTED:-$line} " == *" $line "* && " ${LOADERS:-$1} " == *" $1 "* ]]
}

# OneDrive sometimes locks files under build/; retry when that is the only failure.
gradle() {
	for attempt in 1 2 3 4 5; do
		if ./gradlew "$@" > build-all.log 2>&1; then
			return 0
		fi
		grep -q "clean up\|stale\|being used by another process\|Unable to delete\|Cannot snapshot\|unreadable" build-all.log || { cat build-all.log; return 1; }
		rm -rf build/classes build/resources build/test-results build/reports build/generated 2> /dev/null || true
		sleep 3
	done
	cat build-all.log
	return 1
}

ship() { # ship <built jar> <loader name> <version label>
	local name="Ragdoll Stuff v$VERSION - $2 $3.jar"
	mkdir -p "$GROUPS_OUT/$2/$VERSION"
	cp "$1" "$GROUPS_OUT/$2/$VERSION/$name"
	echo "  $name"
}

fabric_like() { # fabric_like <fabric|quilt> <Loader name> <label> <mc> <compat> <fabric api> <mod menu> <range>
	wanted "$2" "$3" || return 0
	rm -rf "$EXTERNAL/root-$1-$5/libs"
	gradle build "-Ploader=$1" "-Pminecraft_version=$4" "-Pcompat=$5" "-Pfabric_api_version=$6" "-Pmodmenu_version=$7" \
		"-Pminecraft_range=$8" "-Pminecraft_range_name=$3" "-Plibrary_jar=$(libjar "$2" "$3")" "-Plibrary_compile_jar=$(libjar Fabric "$3")"
	ship "$EXTERNAL"/root-$1-$5/libs/*.jar "$2" "$3"
}

neoforge() { # neoforge <label> <mc> <compat> <neoforge> <range>
	wanted NeoForge "$1" || return 0
	rm -rf "$EXTERNAL/neoforge/libs"
	gradle -p neoforge build "-Pminecraft_version=$2" "-Pcompat=$3" "-Pneo_version=$4" "-Pminecraft_range=$5" "-Plibrary_jar=$(libjar NeoForge "$1")"
	ship "$EXTERNAL"/neoforge/libs/*.jar NeoForge "$1"
}

forge() { # forge <label> <compat> <forge> <mc range> <forge range>
	wanted Forge "$1" || return 0
	rm -rf "$EXTERNAL/forge/libs"
	gradle -p forge build "-Pcompat=$2" "-Pforge_version=$3" "-Pminecraft_range=$4" "-Pforge_range=$5" "-Plibrary_jar=$(libjar Forge "$1")"
	ship "$EXTERNAL"/forge/libs/*.jar Forge "$1"
}

# Minecraft 1.21.x: the legacy/ build (obfuscated game, mapped while building) and Java 21. Each group is built
# against its newest version; the groups follow where the game changed (src/mc1_21_2, mc1_21_5, mc1_21_9, mc1_21_11).
legacy_fabric_like() { # legacy_fabric_like <fabric|quilt> <Loader name> <label> <mc> <compat> <fabric api> <mod menu> <range>
	wanted "$2" "$3" || return 0
	rm -rf "$EXTERNAL/legacy-$1-$5/libs"
	gradle -p legacy remapJar "-Ploader=$1" "-Pminecraft_version=$4" "-Pcompat=$5" "-Pfabric_api_version=$6" "-Pmodmenu_version=$7" \
		"-Pminecraft_range=$8" "-Pminecraft_range_name=$3" "-Plibrary_jar=$(libjar "$2" "$3")" "-Plibrary_compile_jar=$(libjar Fabric "$3")" "${@:9}"
	ship "$EXTERNAL"/legacy-$1-$5/libs/*.jar "$2" "$3"
}

legacy_neoforge() { # legacy_neoforge <label> <mc> <compat> <neoforge> <range>
	wanted NeoForge "$1" || return 0
	rm -rf "$EXTERNAL/neoforge/libs"
	gradle -p neoforge jar "-Pminecraft_version=$2" "-Pcompat=$3" "-Pneo_version=$4" "-Pminecraft_range=$5" -Pjava_version=21 "-Plibrary_jar=$(libjar NeoForge "$1")" "${@:6}"
	ship "$EXTERNAL"/neoforge/libs/*.jar NeoForge "$1"
}

legacy_forge() { # legacy_forge <label> <compat> <forge> <mc range> <forge range> [-Pforge_bus=6] [-Pbundle_mixinextras]
	wanted Forge "$1" || return 0
	rm -rf "$EXTERNAL/forge/libs"
	gradle -p forge jar "-Pcompat=$2" "-Pforge_version=$3" "-Pminecraft_range=$4" "-Pforge_range=$5" -Pjava_version=21 "-Plibrary_jar=$(libjar Forge "$1")" "${@:6}"
	ship "$EXTERNAL"/forge/libs/*.jar Forge "$1"
}

neoforge_120() { # neoforge_120 <label> <mc> <compat> <neoforge> <range> [more options]
	wanted NeoForge "$1" || return 0
	rm -rf "$EXTERNAL/neoforge/libs"
	gradle -p neoforge jar "-Pminecraft_version=$2" "-Pcompat=$3" "-Pneo_version=$4" "-Pminecraft_range=$5" -Pjava_version=21 "-Plibrary_jar=$(libjar NeoForge "$1")" "${@:6}"
	ship "$EXTERNAL"/neoforge/libs/*.jar NeoForge "$1"
}

forge_120() { # forge_120 <label> <compat> <forge> <mc range> <forge range>
	wanted Forge "$1" || wanted NeoForge "$1" || return 0
	rm -rf "$EXTERNAL/forge-legacy-$2"/{libs,devlibs}
	gradle -p forge-legacy reobfJar "-Pcompat=$2" "-Pforge_version=$3" "-Pminecraft_range=$4" "-Pforge_range=$5" "-Plibrary_jar=$(libjar Forge "$1")" "-Plibrary_dev_jar=$(libjar ForgeDev "$1")"
	ship "$EXTERNAL/forge-legacy-$2"/libs/*.jar Forge "$1"
}

# This version's jars from an earlier build go first: a jar group taken out must not stay behind.
[ -n "${LINES_WANTED:-}${LOADERS:-}" ] || rm -f {"$OUT","$GROUPS_OUT"}/*/"$VERSION"/"Ragdoll Stuff v$VERSION - "*.jar
echo "Building Ragdoll Stuff $VERSION into $OUT"
for loader in fabric quilt; do
	name=$([ $loader = fabric ] && echo Fabric || echo Quilt)
	fabric_like $loader $name 26.1.x 26.1 mc26_1 0.155.3+26.1.2 18.0.2 '>=26.1 <26.2'
	fabric_like $loader $name 26.2-26.3 26.3 mc26_2 0.165.0+26.3 21.0.0 '>=26.2 <26.4'
	legacy_fabric_like $loader $name 1.20-1.20.1 1.20.1 mc1_20_0 0.92.13+1.20.1 7.2.2 '>=1.20 <1.20.2'
	legacy_fabric_like $loader $name 1.20.2 1.20.2 mc1_20_2 0.91.6+1.20.2 8.0.1 '>=1.20.2 <1.20.3'
	legacy_fabric_like $loader $name 1.20.3-1.20.4 1.20.4 mc1_20_3 0.97.3+1.20.4 9.2.0 '>=1.20.3 <1.20.5'
	legacy_fabric_like $loader $name 1.20.5-1.20.6 1.20.6 mc1_20_5 0.100.8+1.20.6 10.0.0 '>=1.20.5 <1.21'
	legacy_fabric_like $loader $name 1.21-1.21.1 1.21.1 mc1_21_0 0.116.18+1.21.1 11.0.5 '>=1.21 <1.21.2'
	legacy_fabric_like $loader $name 1.21.2-1.21.4 1.21.4 mc1_21_2 0.119.4+1.21.4 13.0.0 '>=1.21.2 <1.21.5'
	legacy_fabric_like $loader $name 1.21.5 1.21.5 mc1_21_5 0.128.2+1.21.5 14.0.0 '>=1.21.5 <1.21.6'
	legacy_fabric_like $loader $name 1.21.6-1.21.8 1.21.8 mc1_21_5 0.136.1+1.21.8 15.0.0 '>=1.21.6 <1.21.9'
	legacy_fabric_like $loader $name 1.21.9-1.21.10 1.21.10 mc1_21_9 0.138.4+1.21.10 16.0.0 '>=1.21.9 <1.21.11'
	legacy_fabric_like $loader $name 1.21.11 1.21.11 mc1_21_11 0.141.6+1.21.11 17.0.0 '>=1.21.11 <1.22'
done
# No Quilt jar for 26.4: Quilt Loader passes itself off as Fabric Loader 0.19.5, and Fabric API for 26.4 needs 0.20.
fabric_like fabric Fabric 26.4.x 26.4.1 mc26_4 0.170.0+26.4.1 22.0.0-rc.3 '>=26.4 <26.5'
neoforge 26.1.x 26.1.2 mc26_1 26.1.2.126 '[26.1,26.2)'
neoforge 26.2-26.3 26.3 mc26_2 26.3.0.101 '[26.2,26.4)'
neoforge 26.4.x 26.4.1 mc26_4 26.4.1.5-beta '[26.4,26.5)'
neoforge_120 1.20.2 1.20.2 mc1_20_2 20.2.93 '[1.20.2,1.20.3)'
neoforge_120 1.20.3 1.20.3 mc1_20_3 20.3.8-beta '[1.20.3,1.20.4)' -Pglue=mc1_20_2
neoforge_120 1.20.4 1.20.4 mc1_20_3 20.4.253 '[1.20.4,1.20.5)'
neoforge_120 1.20.5-1.20.6 1.20.6 mc1_20_5 20.6.144 '[1.20.5,1.21)'
legacy_neoforge 1.21-1.21.1 1.21.1 mc1_21_0 21.1.266 '[1.21,1.21.2)'
legacy_neoforge 1.21.2-1.21.4 1.21.4 mc1_21_2 21.4.161 '[1.21.2,1.21.5)'
legacy_neoforge 1.21.5 1.21.5 mc1_21_5 21.5.101 '[1.21.5,1.21.6)'
legacy_neoforge 1.21.6-1.21.8 1.21.8 mc1_21_5 21.8.57 '[1.21.6,1.21.9)'
legacy_neoforge 1.21.9-1.21.10 1.21.10 mc1_21_9 21.10.64 '[1.21.9,1.21.11)'
legacy_neoforge 1.21.11 1.21.11 mc1_21_11 21.11.48 '[1.21.11,1.22)'
forge 26.1.x mc26_1 26.1.2-64.1.5 '[26.1,26.2)' '[62,)'
forge 26.2-26.3 mc26_2 26.3-66.1.2 '[26.2,26.4)' '[65,)'
forge 26.4.x mc26_4 26.4.1-68.0.1 '[26.4,26.5)' '[67,)'
# Forge bundles MixinExtras, which the mixins use, only from 1.21.10 (Forge 60): before that the jar carries its own.
# Forge 56 (1.21.6) moved to a new event bus (src/forge_bus7class), whose events became records in Forge 59
# (src/forge_bus7); before Forge 56 the jar uses the older one (src/forge_bus6).
# Forge 46 to 49 run on Forge's own names (forge-legacy/). NeoForge for 1.20.1 still is Forge 47 and takes the same jar.
forge_120 1.20-1.20.1 mc1_20_0 1.20.1-47.4.5 '[1.20,1.20.2)' '[46,48)'
forge_120 1.20.2 mc1_20_2 1.20.2-48.1.0 '[1.20.2,1.20.3)' '[48,49)'
forge_120 1.20.3-1.20.4 mc1_20_3 1.20.4-49.2.0 '[1.20.3,1.20.5)' '[49,50)'
legacy_forge 1.20.6 mc1_20_5 1.20.6-50.2.1 '[1.20.6,1.21)' '[50,51)' -Pforge_bus=6 -Pbundle_mixinextras
legacy_forge 1.21-1.21.1 mc1_21_0 1.21.1-52.1.21 '[1.21,1.21.2)' '[51,53)' -Pforge_bus=6 -Pbundle_mixinextras
legacy_forge 1.21.3-1.21.4 mc1_21_2 1.21.4-54.1.22 '[1.21.3,1.21.5)' '[53,55)' -Pforge_bus=6 -Pbundle_mixinextras
legacy_forge 1.21.5 mc1_21_5 1.21.5-55.1.18 '[1.21.5,1.21.6)' '[55,56)' -Pforge_bus=6 -Pbundle_mixinextras
legacy_forge 1.21.6-1.21.8 mc1_21_5 1.21.8-58.1.26 '[1.21.6,1.21.9)' '[56,59)' -Pforge_bus=7class -Pbundle_mixinextras
legacy_forge 1.21.9-1.21.10 mc1_21_9 1.21.10-60.1.18 '[1.21.9,1.21.11)' '[59,61)' -Pbundle_mixinextras
legacy_forge 1.21.11 mc1_21_11 1.21.11-61.2.5 '[1.21.11,1.22)' '[61,62)'
rm -f build-all.log
echo "Merging into three jars per loader"
merge_lines ragdollstuff "Ragdoll Stuff" "$VERSION" "$GROUPS_OUT" "$OUT" "$LIBRARY_VERSION" "$LIBRARY_MERGED"
echo "Done."
