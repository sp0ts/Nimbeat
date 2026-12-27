// Red caída durante saltos, y vuelve: ¿falta audio, aviso falso, se queda callada? Mide lo que tarda cada orden y los informes.
#include <fcntl.h>
#include <unistd.h>
#include <sys/syscall.h>
#include <sys/stat.h>
#include <atomic>
#include <cerrno>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <random>
#include <string>
#include <thread>
#include <vector>
#include "engine/Engine.h"
using namespace nimbeat;using C=std::chrono::steady_clock;
static std::atomic<bool> down{false};static std::atomic<int64_t> have{0};static std::atomic<int> slow{30};static std::atomic<long> failed{0};
extern "C" ssize_t pread(int fd,void*d,size_t n,off_t at){ if(down&&at+(int64_t)n>have){++failed;std::this_thread::sleep_for(std::chrono::milliseconds(slow));if(down){errno=EIO;return -1;}}return syscall(SYS_pread64,fd,d,n,at);}
static double num(const std::string&j,const char*k){auto p=j.find(std::string("\"")+k+"\":");return p==std::string::npos?-1:atof(j.c_str()+p+strlen(k)+3);}
static double ms(C::time_point t){return std::chrono::duration<double,std::milli>(C::now()-t).count();}
int main(int c,char**v){std::mt19937_64 g(atoi(v[1]));const int R=atoi(v[2]);
 for(int a=3;a<c;++a){const std::string f=v[a];long cutW=0,alone=0,cuts=0,falseCut=0,mute=0,lack=0,done=0,nofin=0;double wSeek=0,wStat=0,wStop=0,wPause=0;
  down=false;struct stat st;stat(f.c_str(),&st);double dur;
  auto dec=[&](const char*p){std::string e;int fd=open(p,O_RDONLY);auto d=openDecoder(fd,e);close(fd);return d;};
  {auto s=dec(f.c_str())->format();dur=s.kind==StreamKind::Dsd?s.totalFrames*8.0/s.sampleRate:(double)s.totalFrames/s.sampleRate;}
  for(int r=0;r<R;++r){down=false;Engine e;int fd=open(f.c_str(),O_RDONLY);e.openFile(fd,1);close(fd);std::string er;OutputCaps caps;if(!e.prepare(DsdMode::DoP,caps,er))return 1;
   const uint32_t rate=e.wire().sampleRate;std::atomic<bool> go{true};std::atomic<size_t> got{0};
   std::thread out([&]{std::vector<int32_t> b(4096);auto nx=C::now();while(go){got+=e.pull(b.data(),rate/100);e.finished();nx+=std::chrono::microseconds(1000);std::this_thread::sleep_until(nx);}});
   std::this_thread::sleep_for(std::chrono::milliseconds(g()%60));
   have=st.st_size/8+g()%(st.st_size/2);slow=1+g()%25;down=true;
   const int n=1+g()%6;double last=0;bool ok=true;
   for(int k=0;k<n&&ok;++k){last=(g()%900)/1000.0*dur;auto t=C::now();ok=e.seek(1,last);wSeek=std::max(wSeek,ms(t));t=C::now();std::string s=e.statsJson(0);wStat=std::max(wStat,ms(t));
     if(ok&&(fabs(num(s,"position")-last)>0.15))if(getenv("VP"))printf("POS %s %f %s\n",f.c_str(),last,s.substr(0,200).c_str());
     t=C::now();e.setPaused(true);e.setPaused(false);e.setVolume(1);wPause=std::max(wPause,ms(t));std::this_thread::sleep_for(std::chrono::milliseconds(g()%60));}
   if(!ok){go=false;out.join();e.stop();continue;}
   if(g()%4==0){auto t=C::now();e.stop();wStop=std::max(wStop,ms(t)-slow);go=false;out.join();continue;}
   // vuelve la red y se da la última orden
   const bool order=g()%2;down=false;if(order){last=(g()%900)/1000.0*dur;ok=e.seek(1,last);if(!ok){go=false;out.join();continue;}}
   const auto t=C::now();while(!e.finished()&&ms(t)<8000)std::this_thread::sleep_for(std::chrono::milliseconds(1));
   if(!e.finished())++nofin;
   const std::string s=e.statsJson(0);const bool cut=s.find("interrupted")!=std::string::npos;const double end=num(s,"position");
   if(cut)++cuts;const bool whole=end>dur-0.12;if(!order&&!whole&&!cut){++mute;if(mute<3)printf("  callada sin aviso: acaba %.3f de %.3f tras %.3f\n",end,dur,last);}if(!order&&whole&&cut)++cutW;if(!order)++alone;if(order){++done;if(cut){++falseCut;if(falseCut<3)printf("  aviso: %s\n",s.substr(s.find("interrupted")-1,200).c_str());}if(!whole){++lack;if(lack<3)printf("  falta: acaba %.3f de %.3f tras %.3f\n",end,dur,last);}}
   go=false;out.join();e.stop();}
  printf("%-10s %d rondas: orden final con red %ld: avisos falsos %ld, incompletas %ld, no terminan %ld; sin orden nueva %ld: calladas sin aviso %ld, enteras con aviso %ld; peor salto %.1f informe %.1f pausa/vol %.1f ms, detener por encima de la lectura %.1f ms\n",f.substr(f.rfind('/')+1).c_str(),R,done,falseCut,lack,nofin,alone,mute,cutW,wSeek,wStat,wPause,wStop);fflush(stdout);}
}
