#!/usr/bin/env bash
# sub.sh <raíz engine/src> <binario> <flags> "test1(); test2();"  : compila host_tests con solo esas pruebas
S=/tmp/claude-0/s/419623225895/scratchpad/pr4a
mkdir -p $S/sub_$(basename $2)
python3 - "$4" $S/sub_$(basename $2)/main.cpp <<'P'
import sys
s=open('/home/user/Nimbeat/engine/src/test/cpp/host_tests.cpp').read()
i=s.index('\nint main() {')
s=s[:i]+'''
int main() { char tmpl[] = "/tmp/nimbeat_testXXXXXX"; tmpDir = mkdtemp(tmpl);
%s
 if (system(("rm -rf '" + tmpDir + "'").c_str())) {} printf(failures ? "\\n%%d FALLOS\\n" : "\\nTodo correcto\\n", failures); return failures ? 1 : 0; }
''' % sys.argv[1]
open(sys.argv[2],'w').write(s)
P
FAKE=/home/user/Nimbeat/engine/src/test/cpp/fake
[ -d $FAKE ] && [ -z "$NOFAKE" ] && export FAKE || unset FAKE
$S/ht.sh $1 $2 "$3" $S/sub_$(basename $2)/main.cpp 2>&1 | grep -E "error|warning" | grep -v unused-function
$2 2>&1 | grep -v "^USB start"
