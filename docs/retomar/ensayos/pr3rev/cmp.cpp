// Vuelca un resumen de los bytes del cable de cada caso; se corre con 5bcde41 y con f3f5195.
static std::string sha(const std::vector<uint8_t>& v){ uint64_t h=1469598103934665603ull; for(uint8_t b:v){h^=b;h*=1099511628211ull;} char s[32]; snprintf(s,32,"%016lx",h); return s; }
int main(int argc,char**argv){
  tmpDir=argv[1];
  const std::vector<uint32_t> hi={44100,48000,88200,96000,176400,192000,352800,384000,705600,768000};
  FakeModel q11{"Q11",{{16,2,hi},{24,4,hi},{32,4,hi},{32,4,{88200,176400,352800,705600},true}}};
  FakeModel q11b{"Q11 reloj comun",{{32,4,hi},{24,3,hi},{16,2,hi},{32,4,hi,true}}}; q11b.shared=true;
  FakeModel u1{"UAC1 16/24/32",{{16,2,{44100,48000,88200,96000}},{24,3,{44100,48000,88200,96000}},{32,4,{44100,48000,88200,96000}}},false};
  for(auto*m:{&q11,&q11b}) for(auto&a:m->alts) a.packet=1024;
  std::vector<std::pair<std::string,std::string>> songs;
  bool gen=argc>2;
  for(int rate:{44100,48000,96000,192000,352800}) for(int bits:{16,24}){
    std::string n="c_"+std::to_string(rate)+"_"+std::to_string(bits), p=tmpDir+"/"+n+".flac";
    if(gen) makeFlac(n,refSignal(15000,2,bits,rate),rate,bits);
    songs.push_back({n,p}); }
  if(gen){ auto w=refSignal(15000,2,24,48000); for(size_t i=0;i<w.size();++i) w[i]=(int32_t)((uint32_t)w[i]<<8|(i*37&255)); writeFile(tmpDir+"/c32.wav",makeWav(w,2,48000,32));
    ffmpegConvert(tmpDir+"/c32.wav",tmpDir+"/c32.flac","-strict -2 -c:a flac -sample_fmt s32 -bits_per_raw_sample 32");
    ffmpegConvert(tmpDir+"/c32.wav",tmpDir+"/c32.wv","-c:a wavpack");
    writeFile(tmpDir+"/m16.wav",makeWav(refSignal(15000,1,16,48000),1,48000,16));
    writeFile(tmpDir+"/s8.wav",makeWav(refSignal(24000,2,16,44100),2,44100,16));
    ffmpegConvert(tmpDir+"/s8.wav",tmpDir+"/c.mp3","-c:a libmp3lame -b:a 192k"); ffmpegConvert(tmpDir+"/s8.wav",tmpDir+"/c.m4a","-c:a aac"); ffmpegConvert(tmpDir+"/s8.wav",tmpDir+"/c.opus","-c:a libopus"); ffmpegConvert(tmpDir+"/s8.wav",tmpDir+"/c.ogg","-c:a libvorbis");
    ffmpegConvert(tmpDir+"/c_44100_24.flac",tmpDir+"/alac.m4a","-c:a alac -sample_fmt s32p"); ffmpegConvert(tmpDir+"/c_44100_24.flac",tmpDir+"/a24.aiff","-c:a pcm_s24be"); ffmpegConvert(tmpDir+"/c_44100_24.flac",tmpDir+"/t.tta","-c:a tta");
    ffmpegConvert(tmpDir+"/c_44100_24.flac",tmpDir+"/w24.wv","-c:a wavpack"); ffmpegConvert(tmpDir+"/c_44100_24.flac",tmpDir+"/f32.wav","-c:a pcm_f32le"); ffmpegConvert(tmpDir+"/c_44100_24.flac",tmpDir+"/f64.wav","-c:a pcm_f64le"); ffmpegConvert(tmpDir+"/c_44100_24.flac",tmpDir+"/u8.wav","-c:a pcm_u8"); ffmpegConvert(tmpDir+"/c_44100_24.flac",tmpDir+"/alaw.wav","-c:a pcm_alaw");
    ffmpegConvert(tmpDir+"/c_44100_24.flac",tmpDir+"/f32.wv","-c:a wavpack -sample_fmt fltp");
    int fd=makeDsf(4096*20); std::vector<uint8_t> raw(lseek(fd,0,SEEK_END)); pread(fd,raw.data(),raw.size(),0); writeFile(tmpDir+"/d.dsf",raw); close(fd);
    fd=makeDff(4096*20); raw.resize(lseek(fd,0,SEEK_END)); pread(fd,raw.data(),raw.size(),0); writeFile(tmpDir+"/d.dff",raw); close(fd);
    return failures; }
  for(const char*f:{"c32.wav","c32.flac","c32.wv","m16.wav","c.mp3","c.m4a","c.opus","c.ogg","alac.m4a","a24.aiff","t.tta","w24.wv","f32.wav","f64.wav","u8.wav","alaw.wav","f32.wv"}) if(access((tmpDir+"/"+f).c_str(),R_OK)==0) songs.push_back({f,tmpDir+"/"+f});
  struct W{const char*n;CableWay w;}; 
  std::vector<W> ways={{"plano",{}},{"permiso",{.reduce=true}},{"vol.5",{.volume=.5}},{"eq",{.eq=true}}};
  for(auto*m:{&q11,&q11b,&u1}) for(auto&w:ways) for(auto&s:songs){ auto r=playToDac(*m,{s.second},w.w); printf("%s|%s|%s|alt%d %u/%d %zu %s %s\n",m->name,w.n,s.first.c_str(),r.alt,r.rate,r.bits,r.sent.size(),sha(r.sent).c_str(),r.error.substr(0,90).c_str()); }
  for(auto*m:{&q11,&q11b}) for(auto&w:ways) for(const char*f:{"d.dsf","d.dff"}) for(auto mode:{DsdMode::DoP,DsdMode::NativeMsbFirst}) for(bool pcm:{false,true}){ auto x=w.w; x.mode=mode; x.dsdToPcm=pcm; auto r=playToDac(*m,{tmpDir+"/"+f},x); printf("%s|%s|%s %s|alt%d %u/%d %zu %s %s\n",m->name,w.n,f,pcm?"PCM":mode==DsdMode::DoP?"DoP":"nativo",r.alt,r.rate,r.bits,r.sent.size(),sha(r.sent).c_str(),r.error.substr(0,90).c_str()); }
  fprintf(stderr,"fallos %d\n",failures); return 0; }
