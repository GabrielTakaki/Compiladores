#!/bin/sh
# Compila a IDE e gera Compilador.jar (executar: java -jar Compilador.jar)
cd "$(dirname "$0")"
rm -rf bin && mkdir bin
javac --release 17 -encoding UTF-8 -d bin src/gals/*.java src/*.java || exit 1
printf 'Main-Class: Compilador\n' > bin/manifest.txt
jar cfm Compilador.jar bin/manifest.txt -C bin .
echo "OK: Compilador.jar"
