#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
mkdir -p out
find src/main/java -name '*.java' > out/sources.txt
javac -encoding UTF-8 --release 21 -d out @out/sources.txt
cp -R src/main/resources/web out/
exec java -cp out br.com.lastro.LastroApplication
