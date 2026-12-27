static int fails=0;
#define OK(c,...) do{ if(!(c)){++fails; printf("MAL: " __VA_ARGS__); printf("\n");} }while(0)
struct Rig { Engine e; uint32_t rate; std::vector<int32_t> all; 
  bool open(const std::string&p,const OutputCaps&c,uint32_t out,uint32_t cable,DsdMode m=DsdMode::DoP){ int fd=::open(p.c_str(),O_RDONLY); e.openFile(fd,0); close(fd); std::string er; if(!e.prepare(m,c,er)) return false; e.setOutputBits(out,cable); return true; }
  std::vector<int32_t> pull(size_t n){ std::vector<int32_t> o; std::vector<int32_t> b(2*997); auto t=std::chrono::steady_clock::now(); while(o.size()<2*n){ size_t w=std::min<size_t>(1+(o.size()*7919)%997,n-o.size()/2); while(statNum(e.statsJson(),"buffered")<w && !has(e.statsJson(),"\"eof\":true") && std::chrono::steady_clock::now()-t<std::chrono::seconds(10)) std::this_thread::sleep_for(std::chrono::milliseconds(1)); e.pull(b.data(),w); o.insert(o.end(),b.begin(),b.begin()+2*w);} return o; } };
static std::vector<double> cut(const std::vector<double>&r,size_t f,size_t n){ return {r.begin()+2*f,r.begin()+2*(f+n)}; }
int main(int,char**argv){ tmpDir=argv[1]; const int R=48000; const size_t N=60000;
  auto a=refSignal(N,2,16,R),b=refSignal(N,2,24,R); auto f16=makeFlac("m16",a,R,16),f24=makeFlac("m24",b,R,24); auto r16=scaled(a,16),r24=scaled(b,24);
  writeFile(tmpDir+"/s.wav",makeWav(a,2,R,16)); ffmpegConvert(tmpDir+"/s.wav",tmpDir+"/m.ogg","-c:a libvorbis"); auto rm=floatsOf(tmpDir+"/m.ogg");
  auto caps=[&](std::vector<PcmFormat> f,bool red){OutputCaps c;c.dac=true;c.formats=f;c.reduceBits=red;return c;};
  for(int B:{16,24,32}) for(auto&[nm,path,ref,sb]:std::vector<std::tuple<const char*,std::string,std::vector<double>,int>>{{"16",f16,r16,16},{"24",f24,r24,24},{"ogg",tmpDir+"/m.ogg",rm,32}}){
    Rig g; OK(g.open(path,caps({{(uint32_t)R,(uint32_t)B}},true),std::min(B,24),B),"no abre"); size_t at=0; const bool fewer=sb>B;
    auto chk=[&](size_t n,const char*w,double gain=1,bool proc=false){ auto o=g.pull(n); auto e=cableError(o,cut(ref,at,n),proc?std::min(B,24):B,gain); at+=n; bool ok= proc||fewer? dithered(e):e.same; OK(ok,"cable %d, %s, %s: same%d worst%.3f mean%.3f rms%.3f",B,nm,w,e.same,e.worst,e.mean,e.rms); };
    auto skip=[&](size_t n){ g.pull(n); at+=n; };
    chk(5000,"inicio"); g.e.setVolume(.5); skip(600); chk(4000,"vol .5",.5,true); g.e.setVolume(1); skip(600); chk(4000,"vol 1 otra vez");
    g.e.setDsp(eqOf({{EqType::Peak,1000,3,1}},-3)); skip(3000); g.e.setDsp(DspConfig{}); skip(3000); chk(4000,"ecualizador apagado");
    g.e.setReplayGain(1,-6,true); skip(600); chk(3000,"RG -6",std::pow(10,-6/20.),true); g.e.setReplayGain(0,0,true); skip(600); chk(3000,"RG apagado");
    g.e.setPaused(true); { auto o=g.pull(2000); size_t k=0; for(size_t i=2*600;i<o.size();++i) k+=o[i]!=0; OK(k==0,"pausa con ruido (dither en silencio) %zu",k);} at=(size_t)statNum(g.e.statsJson(),"framesReal"); g.e.setPaused(false); skip(600); chk(3000,"reanudar");
    g.e.seek(0,0.25); std::this_thread::sleep_for(std::chrono::milliseconds(100)); g.pull(600); at=12000+600; if(sb<32) chk(3000,"salto");
    // pasar a la siguiente (jump) de 16
    auto d=decoderFor(f16); if(g.e.jump(d,1)){ std::this_thread::sleep_for(std::chrono::milliseconds(100)); g.pull(600); auto o=g.pull(5000); auto e=cableError(o,cut(r16,600,5000),B); OK(e.same,"cable %d tras %s: salto a la 16 no es exacta",B,nm); } else OK(false,"jump a 16 rechazado B%d %s",B,nm);
    if(B>=24){ auto d=decoderFor(tmpDir+"/m.ogg"); OK(g.e.jump(d,2),"jump ogg"); std::this_thread::sleep_for(std::chrono::milliseconds(100)); g.pull(600); auto o=g.pull(5000); auto e=cableError(o,cut(rm,600,5000),B); OK(B==32?e.same:dithered(e),"jump ogg bytes"); }
    // misma instancia: a Android y de vuelta a otro DAC
    OutputCaps an; an.rates={(uint32_t)R}; OK(g.open(f24,an,24,0),"android"); { auto o=g.pull(8000); OK(cableError(o,cut(r24,0,8000),24).same,"android tras DAC %d no exacta",B); OK(has(g.e.statsJson(),"\"processing\":[]")||!has(g.e.statsJson(),"heard"),"android etiqueta"); }
    OK(g.open(f24,caps({{(uint32_t)R,32}},false),24,32),"dac32"); { auto o=g.pull(8000); OK(cableError(o,cut(r24,0,8000),32).same,"DAC 32 no exacta"); }
  }
  // DoP / nativo con todo cambiando en marcha
  { int fd=makeDsf(4096*60); std::vector<uint8_t> raw(lseek(fd,0,SEEK_END)); pread(fd,raw.data(),raw.size(),0); writeFile(tmpDir+"/d.dsf",raw); close(fd);
    for(auto mode:{DsdMode::DoP,DsdMode::NativeMsbFirst}) { std::vector<int32_t> r[2]; for(int k:{0,1}){ Rig g; auto c=caps({{44100,16},{176400,24}},k); OK(g.open(tmpDir+"/d.dsf",c,24,0,mode),"dsd"); if(k) g.e.setVolume(.1); auto o=g.pull(9000); r[k]=o; if(k){ g.e.setDsp(eqOf({{EqType::Peak,1000,6,1}},0)); g.e.setReplayGain(1,-12,true); g.e.setVolume(.7);} o=g.pull(20000); r[k].insert(r[k].end(),o.begin(),o.end()); if(k) g.e.setVolume(0); o=g.pull(20000); r[k].insert(r[k].end(),o.begin(),o.end()); } OK(r[0]==r[1],"DSD cambia con volumen/eq/ajuste"); } }
  printf("mid: %d MAL, %d internos\n",fails,failures); }
