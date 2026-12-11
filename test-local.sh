#!/usr/bin/env bash
#
# Tests OfficeFloor on this computer, as CI does, without the long running stress tests.
# Installs it again once tested, as Maven does.
# Every repository is built first, with its build-local.sh, as OfficeBootstrap's
# build-all.sh does, so this tests against what was built here.

set -euo pipefail
cd "$(dirname "$0")"

mvn -B -f bom/pom.xml install -DskipStress
