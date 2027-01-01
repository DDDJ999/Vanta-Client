#!/bin/bash
# compiles mod and tests: ./jct.sh
cd "$(dirname "$0")"; rm -rf /tmp/jct; mkdir -p /tmp/jct; unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
/usr/lib/jvm/java-21-openjdk-amd64/bin/javac -J-Xmx2g -proc:none -encoding UTF-8 -Xmaxerrs 5000 -d /tmp/jct -cp "$(cat cp.txt)" src/main/java/dev/vanta/*.java $([ -n "$STUB" ] && find tools/stub -name "*.java") > /tmp/neot.out 2>&1
grep -c "error:" /tmp/neot.out;  grep -A6 "error:" /tmp/neot.out | grep -v "^--" | sed 's#src/main/java/dev/vanta/##' | awk '/error:/{print; getline; gsub(/^ +/,""); print "    " substr($0, 1, 500)}' | head -${1:-60}
