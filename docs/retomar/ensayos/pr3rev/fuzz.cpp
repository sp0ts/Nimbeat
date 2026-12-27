// Oráculo propio: modelos de DAC al azar × colas al azar. No usa wireFor/bitsAt para decidir lo esperado.
struct Sg { std::string n, p; int rate, bits; bool lossy, flt; std::vector<double> ref; };
int main(int argc,char**argv){
  tmpDir=argv[1]; std::mt19937 g(atoi(argv[2])); const int N=atoi(argv[3]);
  auto pick=[&](auto const&v){return v[g()%v.size()];};
  std::vector<Sg> S;
  for(int rate:{44100,48000,96000}){
    auto a=refSignal(5000,2,16,rate),b=refSignal(5000,2,24,rate); std::string t="z"+std::to_string(rate);
    S.push_back({"16@"+t,makeFlac(t+"_16",a,rate,16),rate,16,false,false,scaled(a,16)});
    S.push_back({"24@"+t,makeFlac(t+"_24",b,rate,24),rate,24,false,false,scaled(b,24)});
    auto w=b; for(size_t i=0;i<w.size();++i) w[i]=(int32_t)((uint32_t)w[i]<<8|((i*37+1)&255)); writeFile(tmpDir+"/"+t+"_32.wav",makeWav(w,2,rate,32));
    S.push_back({"32@"+t,tmpDir+"/"+t+"_32.wav",rate,32,false,false,scaled(w,32)});
    std::vector<float> f; for(int32_t x:b) f.push_back((float)(x/8388608.0*.83)); writeFile(tmpDir+"/"+t+"_f.wav",makeFloatWav(f,2,rate));
    S.push_back({"f32@"+t,tmpDir+"/"+t+"_f.wav",rate,32,false,true,floatsOf(tmpDir+"/"+t+"_f.wav")});
    writeFile(tmpDir+"/src.wav",makeWav(refSignal(9000,2,16,rate),2,rate,16));
    ffmpegConvert(tmpDir+"/src.wav",tmpDir+"/"+t+".ogg","-c:a libvorbis -q:a 5"); S.push_back({"ogg@"+t,tmpDir+"/"+t+".ogg",rate,32,true,true,floatsOf(tmpDir+"/"+t+".ogg")});
  }
  const std::vector<std::vector<uint32_t>> RS={{44100,48000,96000},{44100,48000},{48000},{96000},{44100},{48000,96000},{44100,88200,176400}};
  int opened=0,ref=0,ch=0,bad=0,res=0,red=0;
  for(int it=0;it<N;++it){
    FakeModel m; std::string nm; m.uac2=g()%3; m.shared=m.uac2&&g()%3==0; const int k=1+g()%4;
    m.cont=!m.uac2&&g()%4==0;
    std::vector<uint32_t> common=pick(RS);
    for(int i=0;i<k;++i){ FakeAlt a; a.subslot=2+g()%3; a.bits=pick(std::vector<int>{16,24,32,16,24,20,a.subslot*8,0}); a.rates=m.cont?std::vector<uint32_t>{(uint32_t)pick(std::vector<int>{8000,44100,48000}),(uint32_t)pick(std::vector<int>{48000,96000})}:m.shared?common:pick(RS);
      a.channels=g()%8?2:1; a.raw=m.uac2&&g()%8==0; const int pps=m.uac2?8000:1000, fr=a.subslot*a.channels;
      if(g()%3==0) a.packet=std::min(1023,(int)(pick(std::vector<int>{44100,48000,96000})/pps+g()%3)*fr);
      m.alts.push_back(a); char b[120]; snprintf(b,120,"[%d/%d r%u..%u x%zu ch%d raw%d pk%d]",a.bits,a.subslot,a.rates[0],a.rates.back(),a.rates.size(),a.channels,a.raw,a.packet); nm+=b; }
    if(!m.uac2) nm="uac1"+std::string(m.cont?"cont":"")+nm; if(m.shared) nm="shared"+nm; m.name=nm.c_str();
    const bool reduce=g()%2; std::vector<Sg> q; int L=1+g()%4; for(int i=0;i<L;++i) q.push_back(S[g()%S.size()]);
    if(L>1&&g()%2) for(auto&s:q) { while(s.rate!=q[0].rate) s=S[g()%S.size()]; }
    // oráculo: formatos
    auto bitsReal=[&](const FakeAlt&a){return std::min(a.bits,a.subslot*8);};
    auto has_=[&](const FakeAlt&a,uint32_t r){ if(a.raw||a.channels!=2||bitsReal(a)<=0) return false; bool ok=m.cont?r>=a.rates[0]&&r<=a.rates[1]:std::count(a.rates.begin(),a.rates.end(),r)>0; int pk=a.packet?a.packet:m.uac2?1024:1023; return ok&&(int)(r/(m.uac2?8000:1000)+1)*a.subslot*a.channels<=pk; };
    std::vector<std::string> paths; std::string qn; for(auto&s:q){paths.push_back(s.p); qn+=s.n+" ";}
    const CableRun r=playToDac(m,paths,{.reduce=reduce});
    auto die=[&](const std::string&w){ ++bad; printf("MAL %s | %s | cola %s reduce%d → alt%d %d@%u %s\n",w.c_str(),nm.c_str(),qn.c_str(),reduce,r.alt,r.bits,r.rate,r.error.c_str()); };
    const Sg&f=q[0]; int best=0; bool any=false; for(auto&a:m.alts){ if(has_(a,f.rate)) best=std::max(best,bitsReal(a)); for(uint32_t x:{44100u,48000u,88200u,96000u,176400u}) any|=has_(a,x);} 
    const bool must= best>0 && (f.lossy||reduce||best>=(f.flt?24:f.bits)); // a su frecuencia
    if(!r.error.empty()){ ++ref; if(must||(best==0&&any)) die("rechazo indebido"); if(best>0&&!has(r.error,"\"reason\":\"bits\"")) die("motivo"); if(best>0&&statNum(r.error,"hereBits")!=best) die("hereBits"); if(!any&&!has(r.error,"noPcm")) die("noPcm"); continue; }
    ++opened; const FakeAlt&A=m.alts[r.alt-1]; const int B=bitsReal(A);
    if(!has_(A,r.rate)) die("alt que no sirve");
    if(best>0&&r.rate!=(uint32_t)f.rate) die("remuestrea sin necesidad"); if(best==0) ++res;
    if(best>0&&!must) die("suena sin permiso");
    if(best>0&&B<std::min(best,f.flt&&!f.lossy?24:f.bits)) die("quita bits de mas");
    // cada canción unida
    size_t at=0, cs=0; double cd=0; int cr=0;
    for(size_t i=0;i<=r.chained.size();++i){ if(i>0&&!r.chained[i-1]){ // no unida: debía haber motivo
          const Sg&s=q[i]; int b2=0; for(auto&a:m.alts) if(has_(a,s.rate)) b2=std::max(b2,bitsReal(a)); if((int)r.rate==s.rate&&B>=s.bits) die("no une y cabia"); break; }
      if(i>0) ++ch; const Sg&s=q[i]; const std::string&sig=r.signals[i]; const bool conv=s.rate!=(int)r.rate;
      if(statNum(sig,"sentBits")!=B||statNum(sig,"sentRate")!=r.rate) die("etiqueta de formato");
      if(has(sig,"\"conversion\":\"resample\"")!=conv) die("etiqueta de conversion");
      const bool fewer=(conv?32:s.bits)>B; if(has(sig,"\"bits\"")!=fewer) die("etiqueta de bits "+sig); red+=fewer;
      int b2=0; for(auto&a:m.alts) if(has_(a,s.rate)) b2=std::max(b2,bitsReal(a));
      if(conv&&b2>0) die("convierte la "+std::to_string(i+1)+" sin necesidad");
      if(!conv&&!s.lossy&&B<s.bits){ int need=s.flt?24:s.bits; if(!(reduce||B>=need)) die("sin perdida reducida sin permiso"); if(b2>B) die("degradada por encadenar"); }
      size_t n; if(conv){ n=(size_t)llround(s.ref.size()/2.0*r.rate/s.rate)*2; } else n=s.ref.size();
      if(conv){ // en el Vorbis totalFrames puede ser aprox; se deduce
        if(i==r.chained.size()||(!r.chained[i])) { if(cr==s.rate){n=cs+(size_t)llround((cd+s.ref.size()/2.0/s.rate)*r.rate)*2-at;} if(std::llabs((long long)(r.samples.size()-at)-(long long)n)>2) die("largo conv "+std::to_string(r.samples.size()-at)+" vs "+std::to_string(n)); at=r.samples.size(); break; }
        if(cr!=s.rate){cs=at;cd=0;cr=s.rate;} cd+=s.ref.size()/2.0/s.rate; at=cs+(size_t)llround(cd*r.rate)*2; continue; }
      if(cr){ for(long d:{0,-2,2}) if(at+d+n<=r.samples.size()){ auto e=cableError({r.samples.begin()+at+d,r.samples.begin()+at+d+n},s.ref,B); if(e.same||dithered(e)){at+=d;break;} } } cr=0;
      if(r.samples.size()<at+n){ die("faltan muestras"); break; }
      auto e=cableError({r.samples.begin()+at,r.samples.begin()+at+n},s.ref,B);
      if(fewer? !dithered(e) : !e.same) { char b[160]; snprintf(b,160,"bytes de la %zu: same%d worst%.3f mean%.3f rms%.3f",i+1,e.same,e.worst,e.mean,e.rms); die(b);} 
      at+=n; }
    if(at!=r.samples.size()) die("sobran muestras "+std::to_string(r.samples.size()-at));
    for(int32_t x:r.tail) if(x){die("cola no es silencio");break;}
    const uint32_t mask=B<32?(1u<<(32-B))-1:0; for(int32_t x:r.samples) if(x&mask){die("bits de relleno");break;}
  }
  printf("casos %d: suenan %d, no %d, uniones %d, remuestrean %d, reducidas %d, MAL %d, fallos internos %d\n",N,opened,ref,ch,res,red,bad,failures); return 0; }
