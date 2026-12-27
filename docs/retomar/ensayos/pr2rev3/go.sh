#!/bin/bash
# go.sh semilla n
cd /tmp/claude-0/s/419623225895/scratchpad/pr2rev3/fz; mkdir -p o
for t in base head; do for h in 0 1; do ( fs=(f/*); sel=(); for i in "${!fs[@]}"; do [ $((i%2)) = $h ] && sel+=("${fs[$i]}"); done; ./fz_$t $1 $2 "${sel[@]}" > o/$t.$1.$h 2>/dev/null ) & done; done; wait
cat o/base.$1.? > o/base.$1; cat o/head.$1.? > o/head.$1
