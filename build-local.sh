#!/usr/bin/env bash
#
# Builds OfficeFloor on this computer, installing it into the local Maven repository.
# Runs no tests: test-local.sh does.
#
# OfficeBootstrap's build-all.sh runs this for every repository, in order,
# then each test-local.sh. So this repository decides how it is built.

set -euo pipefail
cd "$(dirname "$0")"

mvn -B -f bom/pom.xml install -DskipTests
