import struct,sys,os
d=sys.argv[1]; rate=48000
lens=[3.0,2.2,0.25,4.1,1.3,0.05] if len(sys.argv)<3 else [6,5.2,4.25,7.1,5.3,4.05]
def rev(b): return int('{:08b}'.format(b)[::-1],2)
R=bytes(rev(i) for i in range(256))
for k,s in enumerate(lens):
    n=int(rate*s)+k*7
    # PCM: L=frame+1, R=id*1000+500
    b=bytearray()
    r=struct.pack('<i',k*1000+500)[:3]
    for f in range(n): b+=struct.pack('<i',f+1)[:3]+r
    hdr=b'RIFF'+struct.pack('<I',36+len(b))+b'WAVEfmt '+struct.pack('<IHHIIHH',16,1,2,rate,rate*6,6,24)+b'data'+struct.pack('<I',len(b))
    open(f'{d}/{k}.wav','wb').write(hdr+b)
    # DSF DSD64 nativo: palabra de 32 bits por canal; frame de cable = 4 bytes
    n=int(88200*s)+k*7
    L=b''.join(struct.pack('>I',f+1) for f in range(n)).translate(R)
    Rr=(struct.pack('>I',k*1000+500)*n).translate(R)
    B=4096; blocks=(len(L)+B-1)//B
    data=bytearray()
    for i in range(blocks):
        data+=L[i*B:(i+1)*B].ljust(B,b'\0')+Rr[i*B:(i+1)*B].ljust(B,b'\0')
    fmt=b'fmt '+struct.pack('<QIIIIIIQII',52,1,0,2,2,2822400,1,len(L)*8,B,0)
    dat=b'data'+struct.pack('<Q',12+len(data))
    tot=28+52+12+len(data)
    open(f'{d}/{k}.dsf','wb').write(b'DSD '+struct.pack('<QQQ',28,tot,0)+fmt+dat+data)
