#!/bin/sh
# Light compile check with plain javac and a small heap: ./jc.sh
cd "$(dirname "$0")"
[ -f cp.txt ] || nice -n 19 ionice -c3 ./gradlew --no-daemon --max-workers=1 -q printCp
mkdir -p build/jc
nice -n 19 ionice -c3 /usr/lib/jvm/java-21-openjdk-amd64/bin/javac -J-Xmx1500m -J-XX:+UseSerialGC -proc:none -encoding UTF-8 -Xmaxerrs 2000 -d build/jc -cp "$(cat cp.txt)" $(ls src/main/java/dev/vanta/*.java | grep -v Test.java) 2>&1 | grep -v 'Picked up'
