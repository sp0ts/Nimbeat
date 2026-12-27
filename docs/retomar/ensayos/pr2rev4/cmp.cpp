#include <sstream>
#define private public
#include "engine/Engine.h"
#undef private
#include <fcntl.h>
#include <unistd.h>
#include <cmath>
#include <cstdio>
#include <random>
using namespace nimbeat;
int main(int c,char**v){ // salida modo rates dsd2pcm efectos semilla a b
 FILE*o=fopen(v[1],"wb");const int mode=atoi(v[2]),rate=atoi(v[3]),d2p=atoi(v[4]),fx=atoi(v[5]);std::mt19937 g(atoi(v[6]));
 auto dec=[&](const char*p){std::string e;int fd=open(p,O_RDONLY);auto d=openDecoder(fd,e);close(fd);return d;};
 OutputCaps caps;if(rate)caps.rates={(uint32_t)rate};caps.dsdToPcm=d2p;
 Engine e;int fd=open(v[7],O_RDONLY);e.openFile(fd,1);close(fd);
 if(fx&1)e.setVolume(0.4);if(fx&2){DspConfig d;d.eqOn=true;d.preampDb=-3;d.bands=2;d.band[0]={EqType::Peak,1000,4,1};d.band[1]={EqType::LowShelf,100,3,0.7};d.crossfeed=1;e.setDsp(d);}if(fx&4)e.setReplayGain(1,-4,true);
 e.setOutputBits(24);
 std::string er;if(!e.prepare((DsdMode)mode,caps,er)){puts(er.c_str());return 1;}
 const uint32_t R=e.wire().sampleRate;std::vector<int32_t> b(4096*2);long tot=0;
 auto pull=[&](size_t n,bool save=true){size_t z=0;while(n&&z<20000){size_t k=e.pull(b.data(),std::min<size_t>(n,2048));if(save)fwrite(b.data(),8,k,o);tot+=k;n-=k;if(!k){++z;if(e.finished())break;std::this_thread::sleep_for(std::chrono::microseconds(300));}}return n;};
 auto settle=[&]{for(int i=0;i<20000;++i){{std::lock_guard<std::mutex> l(e.mu_);if(e.cmd_.type==Engine::Command::None&&e.flushPending_)return;}std::this_thread::sleep_for(std::chrono::microseconds(100));}puts("no se cumple");};
 auto mark=[&](int k){int32_t m[2]={0x7fffff00,k};fwrite(m,8,1,o);};
 auto dur=[&](const char*p){auto d=dec(p);auto s=d->format();return s.kind==StreamKind::Dsd?s.totalFrames*8.0/s.sampleRate:(double)s.totalFrames/s.sampleRate;};
 const double A=dur(v[7]);
 pull(R/3);mark(1);
 for(int k=0;k<8;++k){const double at=k==0?0:k==1?A*0.5:(g()%1000)/1000.0*A*0.8;if(!e.seek(1,at)){puts("seek no");break;}settle();mark(2);if(pull(R/4+g()%5000))break;}
 {auto d=dec(v[8]);e.setNext(std::move(d),2);}
 // cerca del final, con la siguiente ya en la cola
 e.seek(1,A-0.6);settle();mark(3);for(int i=0;i<5000&&e.decoderTrack_!=2;++i)std::this_thread::sleep_for(std::chrono::milliseconds(1));pull(R/10);
 bool ok=e.decoderTrack_==2;mark(ok);if(ok){e.seek(1,A-0.9);settle();mark(4);pull(R*3/2);mark(5);
   for(int i=0;i<5000&&e.decoderTrack_!=2;++i)std::this_thread::sleep_for(std::chrono::milliseconds(1));e.seek(2,0.3);settle();mark(6);pull(R/2);}
 auto d=dec(v[7]);bool j=e.jump(d,1);mark(100+j);if(j){settle();}
 pull(1<<28);mark(7);fclose(o);return 0;}
