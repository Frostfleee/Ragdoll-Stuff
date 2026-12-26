#!/usr/bin/env bash
# The release gate. A version is finished only when this prints RELEASE CHECK PASSED and exits with 0.
#
# It checks that nothing was left out (versions, changelog, translations, mixin lists, a test run for every jar), runs the
# unit tests, the in-game self-test on every loader and game version, and the oldest version of every shared jar, and only
# then builds the release jars and checks each of them, its JOML calls included (joml-check.py). Everything that failed
# is listed at the end and in release-check-report.txt. It never retries a failed test: find the cause, fix it and run
# this again.
#
# Usage: ./release-check.sh          everything (several hours)
#        ./release-check.sh --quick  only the checks without the game, and the unit tests (a minute or two)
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

quick=${1:-}
version=$(grep '^mod_version=' gradle.properties | cut -d= -f2)
report=release-check-report.txt
work=$(mktemp -d)
started=$(date +%s)
failed=()
: > "$report"

say() { echo "$*" | tee -a "$report"; }
step() { say; say "=== $*"; }
fail() { failed+=("$1"); say "FAILED: $1"; }

# The builds compile against Frostfleee Library Modules: the unit tests use its Fabric jar for 26.2-26.3 (build the library first).
LIBRARY_VERSION=$(grep '^library_version=' gradle.properties | cut -d= -f2)
TEST_LIBRARY="$(cygpath -u "$LOCALAPPDATA")/frostfleeelib-build/group-jars/Fabric/$LIBRARY_VERSION/Frostfleee Library Modules v$LIBRARY_VERSION - Fabric 26.2-26.3.jar"

unit_tests() {
	./gradlew --stop > /dev/null 2>&1
	[ -f "$TEST_LIBRARY" ] || { echo "Missing the library jar: $TEST_LIBRARY" > "$work/unit.log"; return 1; }
	for attempt in 1 2 3 4; do
		rm -rf build/classes build/resources build/test-results build/generated 2> /dev/null
		./gradlew test --console=plain "-Plibrary_jar=$TEST_LIBRARY" > "$work/unit.log" 2>&1
		local rc=$?
		# OneDrive locking files under build/ says nothing about the tests: only that is tried again.
		grep -aqE "stale outputs|Unable to delete|Cannot snapshot|unreadable" "$work/unit.log" || return $rc
		sleep 8
	done
	return 1
}

step "Nothing left out"
python -I release-check.py static 2>&1 | tee -a "$report"
[ "${PIPESTATUS[0]}" = 0 ] || fail "the checks without the game (above)"

step "Unit tests"
if unit_tests; then
	say "unit tests passed"
else
	grep -aE "FAILED|What went wrong|tests completed" -A3 "$work/unit.log" | cut -c1-240 | head -40 | tee -a "$report"
	fail "unit tests"
fi

if [ "$quick" != "--quick" ]; then
	step "In-game self-test, every loader and game version"
	./selftest-all.sh all 2>&1 | sed -E 's/mobs without a body \[\], problems \[\], //' > "$work/all.txt"
	cut -c1-160 "$work/all.txt" | tee -a "$report"

	step "In-game self-test, the oldest version of every shared jar"
	EDGES=1 ./selftest-all.sh all edge 2>&1 | sed -E 's/mobs without a body \[\], problems \[\], //' > "$work/edge.txt"
	cut -c1-160 "$work/edge.txt" | tee -a "$report"

	step "Self-test results"
	python -I release-check.py results "$work/all.txt" "$work/edge.txt" 2>&1 | tee -a "$report"
	[ "${PIPESTATUS[0]}" = 0 ] || fail "the in-game self-test (above)"

	# A dedicated server (Fabric 26.2-26.3), once without Ragdoll Deaths and once with it in its mods folder: a body
	# falls and an explosion throws it, and a killed zombie becomes a body only with Ragdoll Deaths installed.
	step "Dedicated server, without Ragdoll Deaths and with it"
	deaths_version=$(grep '^mod_version=' "../Ragdoll Deaths/gradle.properties" | cut -d= -f2)
	deaths_jar="$(cygpath -u "$(powershell.exe -NoProfile -Command "[Environment]::GetFolderPath('Desktop')" | tr -d '[:cntrl:]')")/Ragdoll Deaths/Builds/Fabric/$deaths_version/Ragdoll Deaths v$deaths_version - Fabric 26.x.jar"
	for installed in no yes; do
		mkdir -p run/mods
		remove_deaths_jars run/mods
		if [ $installed = yes ]; then
			[ -f "$deaths_jar" ] || { fail "the dedicated server: missing $deaths_jar (run Ragdoll Deaths' release check first)"; continue; }
			cp "$deaths_jar" run/mods/
		fi
		./gradlew --stop > /dev/null 2>&1
		timeout 900 ./gradlew runServer -Pservertest "-Plibrary_jar=$TEST_LIBRARY" > "$work/server-$installed.log" 2>&1
		remove_deaths_jars run/mods
		line=$(grep -a "SERVERTEST RESULT" "$work/server-$installed.log" | tail -1 | sed 's/.*SERVERTEST //')
		say "with Ragdoll Deaths $installed: ${line:-no result ($(grep -a "Exception\|Error" "$work/server-$installed.log" | head -1 | cut -c1-200))}"
		case "$line" in
			"RESULT PASS"*"Ragdoll Deaths installed: $installed,"*) ;;
			*) fail "the dedicated server with Ragdoll Deaths $installed (above; log $work/server-$installed.log)" ;;
		esac
	done

	if [ ${#failed[@]} -eq 0 ]; then
		step "Release jars"
		./gradlew --stop > /dev/null 2>&1
		rm -rf build/classes build/resources build/test-results build/generated 2> /dev/null
		builds="$(cygpath -u "$(powershell.exe -NoProfile -Command "[Environment]::GetFolderPath('Desktop')" | tr -d '[:cntrl:]')")/Ragdoll Stuff/Builds"
		if ./build-all.sh "$builds" > "$work/build.log" 2>&1; then
			python -I release-check.py jars "$builds" "$started" 2>&1 | tee -a "$report"
			[ "${PIPESTATUS[0]}" = 0 ] || fail "the release jars (above)"
			# A jar for several game versions is built on the newest: its JOML calls must exist on the oldest too.
			python -I joml-check.py "$(cygpath -w "$builds")" "$(grep '^mod_version=' gradle.properties | cut -d= -f2)" 2>&1 | tee -a "$report"
			[ "${PIPESTATUS[0]}" = 0 ] || fail "the JOML calls of the release jars (above)"
			# The finished jars, in the mods folder of each game as a player has them: the runs above start from the source.
			step "The finished jars, with Ragdoll Deaths on every game of jartest/games.txt, and alone on 1.20.x"
			stuff="$builds/{loader}/$version/Ragdoll Stuff v$version - {loader} {line}.jar"
			deaths="$(dirname "$(dirname "$builds")")/Ragdoll Deaths/Builds/{loader}/$deaths_version/Ragdoll Deaths v$deaths_version - {loader} {line}.jar"
			SELFTEST=ragdollstuff.selftest "../Frostfleee Library Modules/jartest/play-all.sh" all "$deaths" "$stuff" > "$work/together.txt" 2>&1
			SELFTEST=ragdollstuff.selftest "../Frostfleee Library Modules/jartest/play-all.sh" 1.20.x "$stuff" > "$work/alone.txt" 2>&1
			cut -c1-160 "$work/together.txt" "$work/alone.txt" | tee -a "$report"
			python -I release-check.py played all "$work/together.txt" 1.20.x "$work/alone.txt" 2>&1 | tee -a "$report"
			[ "${PIPESTATUS[0]}" = 0 ] || fail "the finished jars in the game (above)"
		else
			tail -30 "$work/build.log" | cut -c1-240 | tee -a "$report"
			fail "building the release jars"
		fi
	else
		say
		say "The release jars were not built, because something above failed."
	fi
fi

step "Still to check by hand (TESTING.md, New in $version)"
awk -v v="New in $version" 'index($0, "## ") == 1 { on = index($0, v) > 0 } on && /^- \[ \]/' TESTING.md | tee -a "$report"

say
if [ ${#failed[@]} -gt 0 ]; then
	say "RELEASE CHECK FAILED (${#failed[@]}):"
	for item in "${failed[@]}"; do say "  - $item"; done
	exit 1
fi
if [ "$quick" = "--quick" ]; then
	say "QUICK CHECK PASSED. This is not the release check: the game was not started and no jars were built."
else
	say "RELEASE CHECK PASSED"
fi
