import sys,numpy as np
a,b=(np.fromfile(x,'<i4').reshape(-1,2) for x in sys.argv[1:3]); n=min(len(a),len(b))
ma=np.where((a[:n,0]==0x7fffff00))[0]; mb=np.where((b[:n,0]==0x7fffff00))[0]
d=np.abs(a[:n].astype(np.int64)-b[:n]); d[ma]=0
print(f"{sys.argv[3]:28s} cuadros {len(a)} {len(b)} marcas {'iguales' if len(ma)==len(mb) and (ma==mb).all() else 'DISTINTAS'} dif máx {d.max()/256:.2f} LSB24, distintas {int((d>0).any(axis=1).sum())}")
