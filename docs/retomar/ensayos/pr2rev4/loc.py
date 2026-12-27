import sys,numpy as np
a,b=(np.fromfile(x,'<i4').reshape(-1,2) for x in sys.argv[1:3]); m=np.where(a[:,0]==0x7fffff00)[0]
d=np.abs(a.astype(np.int64)-b).max(axis=1)/256; d[m]=0; i=np.where(d>2)[0]
print("marcas",[(int(x),int(a[x,1])) for x in m]); 
if len(i):
  s=np.split(i,np.where(np.diff(i)>50)[0]+1); print([(int(x[0]),int(x[-1]),round(float(d[x[0]:x[-1]+1].max()))) for x in s][:15], 'pico a',np.abs(a[i].astype(np.int64)).max()/2**31)
