#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
mvn -q -pl core -am install
exec mvn -f desktop/pom.xml javafx:run
