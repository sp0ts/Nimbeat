exec(open('mut.py').read())
L=open('mut.log').read().split('\n'); s=[l.split(': rc')[0] for l in L if ': rc 0' in l]
print(' '.join(str(i) for i,m in enumerate(M) if m[0] in s and i!=3))
