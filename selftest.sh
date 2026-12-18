#!/usr/bin/env bash
# Runs the in-world self-test (see src/main/java/.../client/SelfTest.java) for one loader and game version and prints
# its SELFTEST lines. The game creates a world, kills a few mobs and the player, and quits by itself.
#
# Usage: ./selftest.sh fabric|quilt|neoforge|forge <gradle -P properties...>
#   e.g. ./selftest.sh fabric -Pminecraft_version=1.21.10 -Pcompat=mc1_21_9 ...    (1.21.x Fabric/Quilt use legacy/)
# EMF=1 runs it with Entity Model Features, Entity Texture Features and resource packs made for them (Fresh Animations,
# AL's packs) installed in the test game, then takes them out again (see selftest-emf.py).
set -uo pipefail
cd "$(dirname "$0")"
# Python as a plain program. The Microsoft Store's "python" (Python Install Manager) runs it inside an app package,
# which sees a copy of AppData\Local of its own: the build folders there (library and release jars) look empty to it.
python() {
	local exe
	for exe in "$(cygpath -u "${LOCALAPPDATA:-}")"/Python/bin/python.exe "$(cygpath -u "${LOCALAPPDATA:-}")"/Python/pythoncore-*/python.exe \
		"/c/Program Files"/Python3*/python.exe; do
		if [ -x "$exe" ]; then
			"$exe" "$@"
			return
		fi
	done
	command python "$@"
}
loader=$1; shift
case $loader in
	fabric) dir=legacy; extra=("-Ploader=fabric") ;;
	quilt) dir=legacy; extra=("-Ploader=quilt" -PquiltRun) ;;
	fabric26) dir=.; extra=("-Ploader=fabric") ;;
	quilt26) dir=.; extra=("-Ploader=quilt" -PquiltRun) ;;
	neoforge) dir=neoforge; extra=() ;;
	# Forge's development run reads the mod's resources from the build folder by its real path, which a sandbox that
	# redirects AppData can hide; the self-test builds Forge in the home folder instead.
	forge) dir=forge; extra=("-Pbuild_root=$HOME/.ragdollstuff-selftest") ;;
esac
log=$(mktemp)
# The game stays off the screen and away from the mouse for the whole run (see test-window-guard.ps1).
guard_stop=$(mktemp -u)
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "$(cygpath -w "$PWD/test-window-guard.ps1")" "$(cygpath -w "$guard_stop")" > /dev/null 2>&1 &
trap 'touch "$guard_stop"' EXIT
# A 1.21.x Quilt run loads the library from its mods folder: the real jar, with the Fabric API modules inside it, as a
# player has it (Loom leaves out the jars nested in a library it maps for a development run, see legacy/build.gradle).
rm -f legacy/run/mods/frostfleee-library-modules-selftest.jar
if [ "$loader" = quilt ]; then
	library_in_mods=""
	for arg in "$@"; do
		case $arg in -Plibrary_jar=*) library_in_mods=${arg#-Plibrary_jar=} ;; esac
	done
	[ -f "$library_in_mods" ] || { echo "SELFTEST RESULT FAIL: missing the library jar $library_in_mods"; exit 1; }
	mkdir -p legacy/run/mods
	cp "$library_in_mods" legacy/run/mods/frostfleee-library-modules-selftest.jar
	trap 'touch "$guard_stop"; rm -f legacy/run/mods/frostfleee-library-modules-selftest.jar' EXIT
fi
# DEATHS_JAR=<a Ragdoll Deaths jar> runs the test game with Ragdoll Deaths installed too (its mods folder), as players
# have it: without Ragdoll Deaths there are no death bodies. It is taken out again afterwards.
case $loader in
	fabric26|quilt26) gamedir=run ;;
	fabric|quilt) gamedir=legacy/run ;;
	neoforge) gamedir="$(cygpath -u "$LOCALAPPDATA")/ragdollstuff-build/neoforge/run" ;;
	forge) gamedir="$HOME/.ragdollstuff-selftest/forge/run" ;;
esac
# Takes every Ragdoll Deaths jar out of a mods folder, whatever its name: a copy left there by hand once (named
# rd-fabric-26.2-26.3.jar) made every run see Ragdoll Deaths, the "alone" runs and the server check without it included.
remove_deaths_jars() {
	local jar
	for jar in "$1"/*.jar; do
		[ -f "$jar" ] || continue
		if unzip -l "$jar" 2> /dev/null | grep -q "com/frostfleee/ragdolldeaths/"; then
			echo "(took a Ragdoll Deaths jar out of $1: $(basename "$jar"))" >&2
			rm -f "$jar"
		fi
	done
}
mkdir -p "$gamedir/mods"
remove_deaths_jars "$gamedir/mods"
if [ -n "${DEATHS_JAR:-}" ]; then
	[ -f "$DEATHS_JAR" ] || { echo "SELFTEST RESULT FAIL: missing the Ragdoll Deaths jar $DEATHS_JAR"; exit 1; }
	cp "$DEATHS_JAR" "$gamedir/mods/"
	trap 'touch "$guard_stop"; remove_deaths_jars "$gamedir/mods"; rm -f legacy/run/mods/frostfleee-library-modules-selftest.jar' EXIT
fi
if [ -n "${EMF:-}" ]; then
	case $loader in
		fabric26|quilt26) run=run; emfloader=fabric ;;
		fabric|quilt) run=legacy/run; emfloader=fabric ;;
		neoforge) run="$(cygpath -u "$LOCALAPPDATA")/ragdollstuff-build/neoforge/run"; emfloader=neoforge ;;
		forge) run="$HOME/.ragdollstuff-selftest/forge/run"; emfloader=forge ;;
	esac
	game=""
	for arg in "$@"; do
		case $arg in
			-Pminecraft_version=*) game=${arg#-Pminecraft_version=} ;;
			-Pforge_version=*) [ -z "$game" ] && game=${arg#-Pforge_version=} && game=${game%%-*} ;;
		esac
	done
	cache="$HOME/.ragdollstuff-selftest/emf-cache"
	# Exactly the files it chose: the cache keeps older versions too, and two copies of EMF in mods/ is two mods.
	emf_files=$(python selftest-emf.py "$emfloader" "$game" "$(cygpath -w "$cache")" | tr -d '\r') || { echo "EMF mode: no EMF for $emfloader $game"; exit 1; }
	mkdir -p "$run/mods" "$run/resourcepacks"
	rm -f "$run"/mods/entity_model_features-*.jar "$run"/mods/entity_texture_features-*.jar
	while read -r kind file; do
		case $kind in
			mod) cp "$cache/mods/$file" "$run/mods/" ;;
			pack) cp "$cache/packs/$file" "$run/resourcepacks/" ;;
		esac
	done <<<"$emf_files"
	touch "$run/options.txt"
	cp "$run/options.txt" "$run/options.txt.before-emf"
	# every pack, listed both as chosen and as allowed although made for another game version
	packs=$(sed -n 's/^pack //p' <<<"$emf_files" | python -c "import json,sys; print(json.dumps(['file/'+l.strip() for l in sys.stdin if l.strip()]))")
	grep -v '^resourcePacks:\|^incompatibleResourcePacks:' "$run/options.txt.before-emf" > "$run/options.txt"
	echo "resourcePacks:[\"vanilla\",${packs#[}" >> "$run/options.txt"
	echo "incompatibleResourcePacks:$packs" >> "$run/options.txt"
	# The game only applies newly listed packs from its next start: the first run just registers them.
	timeout 1500 ./gradlew -p "$dir" runClient -Pselftest "${extra[@]}" "$@" > /dev/null 2>&1
	timeout 1500 ./gradlew -p "$dir" runClient -Pselftest "${extra[@]}" "$@" > "$log" 2>&1
	rc=$?
	echo "EMF mode: $(grep -a 'Reloading ResourceManager' "$log" | head -1 | tr ',' ' ' | grep -o 'file/' | wc -l) resource packs applied"
	rm -f "$run"/mods/entity_model_features-*.jar "$run"/mods/entity_texture_features-*.jar
	sed -n 's/^pack //p' <<<"$emf_files" | while read -r pack; do rm -f "$run/resourcepacks/$pack"; done
	mv "$run/options.txt.before-emf" "$run/options.txt"
else
	# OneDrive sometimes locks files under build/; try again when that is what stopped the build.
	for attempt in 1 2 3 4; do
		timeout 1500 ./gradlew -p "$dir" runClient -Pselftest "${extra[@]}" "$@" > "$log" 2>&1
		rc=$?
		if grep -aqE "stale outputs|Unable to delete|being used by another process|Cannot snapshot|unreadable" "$log"; then
			rm -rf "$dir/build/classes" "$dir/build/resources" 2> /dev/null
			sleep 5
			continue
		fi
		# This computer's network can drop for a moment (2026-12-03 10:10: no DNS, and NeoForge's build could not fetch
		# Minecraft's version manifest, which it reads on every run). When that stopped the build before the game started
		# (no line from the game's own threads), wait and try again; a game that started is never run twice.
		if ! grep -aq "\[main/" "$log" && grep -aqE "UnresolvedAddressException|UnknownHostException|java\.net\.ConnectException|Could not resolve host" "$log"; then
			echo "network down while setting up the game (attempt $attempt): trying again in 30 s"
			sleep 30
			continue
		fi
		break
	done
fi
# Gradle can still be writing the game's last lines into the log when it hands control back (once, 2026-11-28, the
# RESULT line arrived after it had been looked for): wait for Gradle's own closing line, written last, before reading.
for wait in $(seq 1 60); do
	grep -aqE "^BUILD (SUCCESSFUL|FAILED)" "$log" && break
	sleep 1
done
grep -a "SELFTEST title\|SELFTEST in world\|SELFTEST [0-9]\|Loading Minecraft .* with \(Fabric\|Quilt\)\|Mixing .* from frostfleeelib|SELFTEST \|Exception\|Disabling ragdolls\|Physics ragdoll failed" "$log" | grep -v "^\s*at " | sed 's/^.*\(SELFTEST\)/\1/' | cut -c1-220 | head -40
# Last and uncut: selftest-all.sh reads this line, however much came before it.
grep -a "SELFTEST RESULT" "$log" | sed 's/^.*\(SELFTEST\)/\1/'
echo "mixins applied: $(grep -ac 'from frostfleeelib\|from #frostfleeelib' "$log")  gradle rc=$rc  log=$log"
