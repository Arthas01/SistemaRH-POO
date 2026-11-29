#!/usr/bin/env bash
set -e
cd "$(dirname "$0")"
mkdir -p bin
javac -encoding UTF-8 -d bin src/*.java src/*/*.java
java -cp bin src.TuiMain
