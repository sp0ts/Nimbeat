import random,struct,math,sys
r=random.Random(77)
def pcm(sec,rate=44100):
    n=int(sec*rate); a=0; out=bytearray()
    for i in range(n):
        env=0.25+0.2*math.sin(i/9000)
        for c in (0,1): out+=struct.pack('<h',int(max(-32700,min(32700,32767*env*(math.sin(i*0.05*(1+c*.3))*.5+r.uniform(-1,1)*.5)))))
    return bytes(out)
def wav(p,d,rate=44100):
    open(p,'wb').write(b'RIFF'+struct.pack('<I',36+len(d))+b'WAVEfmt '+struct.pack('<IHHIIHH',16,1,2,rate,rate*4,4,16)+b'data'+struct.pack('<I',len(d))+d)
wav('../a.wav',pcm(9.3)); wav('../s.wav',pcm(3.1)); wav('../l.wav',pcm(25))
def dsd(n): return [bytes(r.getrandbits(8) for _ in range(n)) for _ in range(2)]
n=700001; ch=dsd(n); bl=4096; g=b''
for i in range(0,n,bl):
    for c in ch: g+=c[i:i+bl].ljust(bl,b'\x69')
open('x.dsf','wb').write(b'DSD '+struct.pack('<QQQ',28,28+52+12+len(g)+50,28+52+12+len(g))+b'fmt '+struct.pack('<QIIIIIIQII',52,1,0,2,2,2822400,1,n*8,4096,0)+b'data'+struct.pack('<Q',12+len(g))+g+b'ID3'+b'\0'*47)
il=bytes(x for p in zip(*ch) for x in p)
prop=b'SND '+b'FS  '+struct.pack('>QI',4,2822400)+b'CHNL'+struct.pack('>QH',10,2)+b'SLFTSRGT'+b'CMPR'+struct.pack('>Q',20)+b'DSD \x0enot compressed\0'
body=b'DSD '+b'FVER'+struct.pack('>QI',4,0x01050000)+b'PROP'+struct.pack('>Q',len(prop))+prop+b'DSD '+struct.pack('>Q',len(il))+il+b'ID3 '+struct.pack('>Q',30)+b'\0'*30
open('x.dff','wb').write(b'FRM8'+struct.pack('>Q',len(body))+body)
open('../c.bin','wb').write(bytes(r.getrandbits(8) for _ in range(400000)))
