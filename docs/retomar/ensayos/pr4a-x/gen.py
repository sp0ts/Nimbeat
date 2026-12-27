import struct,sys
n=10*44100
d=b''.join(struct.pack('<HH',i&0x7fff,(i>>15)&0x7fff) for i in range(n))
open('x/p.wav','wb').write(b'RIFF'+struct.pack('<I',36+len(d))+b'WAVEfmt '+struct.pack('<IHHIIHH',16,1,2,44100,176400,4,16)+b'data'+struct.pack('<I',len(d))+d)
