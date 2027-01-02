#!/bin/bash
# game.sh <test> <seconds> "<libs in /home/claude/neolibs, by part of the name>" : a real 1.21.1 NeoForge game with one of the in-game tests. Log in /tmp/n_<test>.log
cd "$(dirname "$0")"; unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS; W=$PWD; K=$1
ls /home/claude/neolibs | grep -qi baritone && export STUB= || export STUB=1
exec 9>/tmp/gradle.lock; flock 9
./jct.sh 20 > /tmp/n_compile.txt; if [ "$(head -1 /tmp/n_compile.txt)" != 0 ]; then cat /tmp/n_compile.txt; exit 1; fi
rm -rf build/tc; mkdir -p build/tc/java/main build/tc/resources/main run/mods run/config; cp -r /tmp/jct/* build/tc/java/main/; cp -r src/main/resources/* build/tc/resources/main/
sed -i 's/\${[a-z_]*}/4.1/' build/tc/resources/main/META-INF/neoforge.mods.toml
rm -f run/mods/* run/config/vanta*.toml; for l in $3; do cp /home/claude/neolibs/*$l*.jar run/mods/ || exit 1; done
python3 -I tools/loosen.py
R=/root/.gradle/caches/modules-2/files-2.1; f() { find $R/$1 -name "$2" | head -1; }
M=$(f cpw.mods/securejarhandler/3.0.8 '*.jar'):$(f org.ow2.asm/asm/9.7 '*.jar'):$(f org.ow2.asm/asm-commons/9.7 '*.jar'):$(f org.ow2.asm/asm-tree/9.7 '*.jar'):$(f org.ow2.asm/asm-util/9.7 '*.jar'):$(f org.ow2.asm/asm-analysis/9.7 '*.jar'):$(f cpw.mods/bootstraplauncher/2.0.2 '*.jar'):$(f net.neoforged/JarJarFileSystems/0.4.1 '*.jar')
L=build/moddev/clientLegacyClasspath.txt; CP=$(tr '\n' ':' < $L)$W/build/moddev/artifacts/neoforge-21.1.100.jar:$M
cp /home/claude/buddy/run-api/options.txt run/ 2>/dev/null; cd run
export MOD_CLASSES="vanta%%$W/build/tc/java/main:vanta%%$W/build/tc/resources/main" LIBGL_ALWAYS_SOFTWARE=1
timeout -k 10 $2 xvfb-run -a -s "-screen 0 1280x720x24" /usr/lib/jvm/java-21-openjdk-amd64/bin/java -Xmx3g -p "$M" --add-modules ALL-MODULE-PATH --add-opens java.base/java.util.jar=cpw.mods.securejarhandler --add-opens java.base/java.lang.invoke=cpw.mods.securejarhandler --add-exports java.base/sun.security.util=cpw.mods.securejarhandler --add-exports jdk.naming.dns/com.sun.jndi.dns=java.naming \
 -DlegacyClassPath.file=$W/$L "-DignoreList=securejarhandler-3.0.8.jar,asm-9.7.jar,asm-commons-9.7.jar,asm-tree-9.7.jar,asm-util-9.7.jar,asm-analysis-9.7.jar,bootstraplauncher-2.0.2.jar,JarJarFileSystems-0.4.1.jar,mixinextras-neoforge-0.4.1.jar,client-extra,neoforge-" -DmergeModules=jna-5.10.0.jar,jna-platform-5.10.0.jar -Djava.net.preferIPv6Addresses=system -Dfml.earlyprogresswindow=false -Dvanta.shift=$K -Dvanta.autotest=false $DBG \
 -cp "$CP" cpw.mods.bootstraplauncher.BootstrapLauncher --launchTarget forgeclientuserdev --version 21.1.100 --assetIndex ${IDX:-5} --assetsDir /root/.gradle/caches/forge_gradle/assets --gameDir . --fml.neoForgeVersion 21.1.100 --fml.fmlVersion 4.0.35 --fml.mcVersion 1.21.1 --fml.neoFormVersion 20240808.144430 --username Dev --accessToken 0 $ARGS > /tmp/n_$K.log 2>&1 9>&-
echo "== $K (exit $?)"; grep -E "AUTOTEST. (PASS|FAIL|ALL|[0-9]+ FAILED)" /tmp/n_$K.log | cut -c1-320
