import sys
R={}
for l in open(f's2-{sys.argv[1]}.txt'):
        k=l[:38].strip(); f=l[38:].split()
        if '|' not in k or 'ROTO' in k: continue
        g='congela' if 'congela' in k else 'resto'; t=R.setdefault(g,[0,0]); t[0]+=int(f[1]); t[1]+=int(f[4])
        if int(f[1]) and g=='resto': print(l)
print('[rechazos, subidas]',R)
