#!/usr/bin/env python3
"""mutate.py <archivo de mutaciones.py> <filtros…>: aplica cada una, corre las pruebas y la deshace."""
import subprocess, sys, runpy, re
R='/home/user/Nimbeat/'
muts=runpy.run_path(sys.argv[1])['M']; filt=sys.argv[2:]
for name,f,a,c in muts:
    p=R+f; s=open(p).read()
    if s.count(a)<1: print('??',name,'no calza'); continue
    open(p,'w').write(s.replace(a,c,1))
    try:
        cmd=['/opt/nimbeat-mvn/run.sh','/opt/nimbeat-logs/pr4b-mut.log',':app:testDebugUnitTest']+sum((['--tests',x] for x in filt),[])+['--continue','--max-workers=2']
        subprocess.run(cmd,capture_output=True)
        log=open('/opt/nimbeat-logs/pr4b-mut.log').read()
        fails=re.findall(r'^(\w+Test) > (\S+) FAILED',log,re.M); comp=re.findall(r'^e: .*',log,re.M)
        print(('NO COMPILA '+comp[0]) if comp else ('viva!!' if not fails else 'muerta'),'|',name,'|',', '.join(x[1] for x in fails[:4]),flush=True)
    finally: open(p,'w').write(s)
