int main(int,char**argv){ tmpDir=argv[1]; auto a=refSignal(9000,2,16,48000),b=refSignal(9000,2,24,44100),c=refSignal(9000,2,24,48000);
 auto s1648=makeFlac("e1",a,48000,16), s2444=makeFlac("e2",b,44100,24), s2448=makeFlac("e3",c,48000,24);
 FakeModel tight{"UAC1 192 bytes",{{16,2,{44100,48000},false,192}},false}, only48{"UAC1 solo 48, 192 bytes",{{16,2,{48000},false,192}},false}, d48{"16/48 comun",{{16,2,{48000},false,200}},false};
 FakeModel mp{"5.1",{{16,2,{48000}}}};
 for(auto&[m,p,n]:std::vector<std::tuple<FakeModel*,std::string,const char*>>{{&tight,s1648,"16/48"},{&only48,s1648,"16/48"},{&d48,s2444,"24/44.1 sin permiso"},{&d48,s2448,"24/48 sin permiso"}}){ auto r=playToDac(*m,{p}); printf("%s + FLAC %s → alt%d %d bits @%u | %s | %s\n",m->name,n,r.alt,r.bits,r.rate,r.error.c_str(),r.signals.empty()?"":r.signals[0].c_str()); }
#ifndef BASE
 writeFile(tmpDir+"/6.wav",makeWav(refSignal(9000,6,24,48000),6,48000,24)); auto r=playToDac(mp,{tmpDir+"/6.wav"}); printf("5.1 24 bits en DAC de 16 → %s\n",r.error.c_str());
#endif
}
