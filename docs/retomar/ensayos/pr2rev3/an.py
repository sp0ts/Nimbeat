import sys,collections
b={};
def load(p):
    d={}
    for l in open(p):
        x=l.rstrip('\n').split('|')
        if len(x)<13: continue
        d[(x[0],int(x[1]))]=dict(desc=x[2],op=x[3]=='1',good=int(x[4]),n=int(x[5]),pre=int(x[6]),same=x[7]=='1',c0=x[8],cut=x[9],f=int(x[10]),r=int(x[11]),sk=x[12])
    return d
b=load(sys.argv[1]);h=load(sys.argv[2]); show=int(sys.argv[3]) if len(sys.argv)>3 else 4
cat=collections.Counter(); ex=collections.defaultdict(list); fm=collections.Counter()
tot=0
for k,x in h.items():
    y=b.get(k); 
    if not y: cat['sin base']+=1; continue
    tot+=1; run=x['desc'].split('run')[1].split()[0]
    def add(c):
        cat[c]+=1; ex[c].append((k,x,y)); fm[(c,k[0],run)]+=1
    if x['c0']!='-': add('limpia con aviso')
    if y['op'] and not x['op']: add('A abre en main y no aqui')
    if x['op']:
        if x['n']<y['n']-0 and x['n']<x['good']: add('B menos audio que main')
        if x['pre']+0<y['pre'] : add('B2 menos prefijo bueno que main')
        if x['same'] and x['cut']!='-': add('C aviso falso')
        if not x['same'] and x['cut']=='-': add('D falta/distinto sin aviso' if x['n']<x['good'] else 'D2 distinto largo>= sin aviso')
        if x['cut']=='S': add('E culpa al archivo')
        if x['same']: add('ok entera')
    if y['same']: add('main entera')
print('casos',tot); 
for c,n in cat.most_common(): print(c,n)
for c in sorted(ex):
    if c[0] in 'ABCDEl':
        print('==',c, collections.Counter((k[0],x['desc'].split('run')[1].split()[0]) for k,x,y in ex[c]).most_common(12))
        for k,x,y in ex[c][:show]: print('  ',k,x['desc'],'good',x['good'],'head',x['n'],x['pre'],x['cut'],'sk',x['sk'],'f',x['f'],'| main',y['op'],y['n'],y['pre'],y['sk'],'f',y['f'])
