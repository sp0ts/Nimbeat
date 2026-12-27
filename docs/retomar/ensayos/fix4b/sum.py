import sys,re
b=sys.argv[1]
if b=='s2':
    R={}
    for l in sys.stdin:
        m=re.match(r'(.{38}) +(\d+) +(\d+) +(\d+) +([\d.]+) +(\d+) +([\d.]+) +(\S+) +(\S+) +(\S+) +(\d+) +(\S+)',l)
        if not m: continue
        k=m[1].strip(); t=R.setdefault('roto' if k.startswith('ROTO') else 'sano',[0]*4+[0,0])
        for i,g in enumerate((2,3,4,6)): t[i]+=int(m[g])
        t[4]=max(t[4],float(m[7])); t[5]=max(t[5],int(m[11]))
    print('s2 [órdenes,rech,fuerte,sube,maxdB,maxms]',R)
else:
    t=sys.stdin.read()
    rej=sum(int(x) for x in re.findall(r'(?:rechazos |: )(\d+)(?:/1200|/25 re)',t))
    print(b,'rechazos',rej,'pegada',max([int(x) for x in re.findall(r'pegada +(\d+)',t)] or [0]),'maxdB',max([float(x) for x in re.findall(r'([\d.]+) dB,? +(?:llega|\d+ ms)',t)] or [0]),re.findall(r'TOTAL.*',t))
