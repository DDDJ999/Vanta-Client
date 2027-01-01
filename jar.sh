#!/bin/bash
# jar.sh <seconds> "<libs>": starts the game with the finished jar, the way a player has it. Log /tmp/n_jar.log
cd "$(dirname "$0")"; sed -e 's/^\.\/jct\.sh.*$//' -e 's/^rm -rf build\/tc.*$/mkdir -p run\/mods run\/config/' -e "s/^sed -i .*4.0.2.10.*$//" -e 's/^python3 -I tools\/loosen.py/cp build\/libs\/vanta-neoforge-1.21.1-4.0.2.10.jar run\/mods\/; python3 -I tools\/loosen.py/' -e 's/^export MOD_CLASSES=[^ ]* /export /' game.sh > /tmp/jargame.sh; sed -i "s#cd \"\$(dirname \"\$0\")\"#cd $PWD#" /tmp/jargame.sh; bash /tmp/jargame.sh jar "$1" "$2"
