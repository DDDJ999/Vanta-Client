#!/bin/bash
# many.sh "kind:secs:libs with spaces" ... : one after the other, results in /tmp/many.out, ends with END
cd "$(dirname "$0")"; : > /tmp/many.out; for x in "$@"; do IFS=: read k s l <<<"$x"; ./game.sh $k $s "baritone $l" >> /tmp/many.out 2>&1; done; echo END >> /tmp/many.out
