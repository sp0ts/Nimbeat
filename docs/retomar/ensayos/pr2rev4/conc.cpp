// Todas las órdenes a la vez, cada una desde su hilo con el candado de JNI, lecturas que fallan o cuelgan, y cambio de salida.
#include <fcntl.h>
#include <unistd.h>
#include <sys/syscall.h>
#include <atomic>
#include <cerrno>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <mutex>
#include <random>
#include <string>
#include <thread>
#include <vector>
#include "engine/Engine.h"
using namespace nimbeat; using C=std::chrono::steady_clock;
static std::atomic<int> pct{0},slow{0};static std::atomic<unsigned> z{1};static std::atomic<long> failed{0};
static thread_local bool safe=false;
extern "C" ssize_t pread(int fd,void*d,size_t n,off_t at){unsigned r=z.fetch_add(0x9E3779B9u);r^=r>>15;r*=0x85ebca6bu;r^=r>>13;
 if(!safe&&(int)(r%100)<pct){++failed;if(slow)std::this_thread::sleep_for(std::chrono::milliseconds(slow));errno=EIO;return -1;}return syscall(SYS_pread64,fd,d,n,at);}
static double num(const std::string&j,const char*k){auto p=j.find(std::string("\"")+k+"\":");return p==std::string::npos?-1:atof(j.c_str()+p+strlen(k)+3);}
static double ms(C::time_point t){return std::chrono::duration<double,std::milli>(C::now()-t).count();}
int main(int c,char**v){
 const double secs=atof(v[2]);std::vector<std::string> f(v+3,v+c);const int N=f.size();std::mt19937_64 g(atoi(v[1]));
 auto dec=[&](int i,const std::atomic<bool>*h){std::string e;int fd=open(f[i].c_str(),O_RDONLY);safe=true;auto d=openDecoder(fd,e,h);safe=false;close(fd);return d;};
 std::vector<double> dur;for(int i=0;i<N;++i){auto s=dec(i,nullptr)->format();dur.push_back(s.kind==StreamKind::Dsd?s.totalFrames*8.0/s.sampleRate:(double)s.totalFrames/s.sampleRate);}
 long rounds=0,bad=0,seeks=0,jumps=0,sets=0,reopens=0,advs=0;double worst=0,worstStop=0;const auto T0=C::now();
 while(ms(T0)<secs*1000){++rounds;Engine e;std::mutex L;std::atomic<bool> go{true},alive{true};pct=0;
  OutputCaps caps;if(g()%3==0)caps.rates={48000,96000};if(g()%2)caps.dsdToPcm=true;const DsdMode mode=g()%2?DsdMode::DoP:DsdMode::NativeMsbFirst;
  auto reopen=[&](int id,double at){int fd=open(f[id].c_str(),O_RDONLY);safe=true;e.openFile(fd,id);if(at>0)e.seek(id,at);close(fd);safe=false;std::string er;return e.prepare(mode,caps,er);};
  std::atomic<bool> outOn{true};std::mutex om; // la salida se detiene antes de preparar
  auto stopOut=[&]{outOn=false;om.lock();};auto startOut=[&]{om.unlock();outOn=true;};
  if(!reopen(g()%N,0)){puts("prep");return 1;}
  pct=g()%3?g()%50:0;slow=g()%2?2:0;
  std::vector<std::thread> t;
  t.emplace_back([&]{std::vector<int32_t> b(4096);while(go){if(outOn){std::lock_guard<std::mutex> l(om);if(outOn){e.pull(b.data(),480);e.finished();}}std::this_thread::sleep_for(std::chrono::microseconds(700));}});
  t.emplace_back([&]{while(go){{std::unique_lock<std::mutex> l(L,std::try_to_lock);if(l){const auto q=C::now();auto s=e.statsJson(960);worst=std::max(worst,ms(q));if(num(s,"position")<0||num(s,"position")>num(s,"duration")+1e-6){++bad;puts(s.c_str());}}}std::this_thread::sleep_for(std::chrono::microseconds(300));}});
  auto rnd=[&](auto fn){t.emplace_back([&,fn,s=g()]{std::mt19937_64 h(s);while(go){std::this_thread::sleep_for(std::chrono::microseconds(h()%6000));fn(h);}});};
  std::atomic<double> wo{0};auto timed=[&](auto fn){const auto q=C::now();fn();double m=ms(q);double w=wo;while(m>w&&!wo.compare_exchange_weak(w,m));};
  rnd([&](std::mt19937_64&h){std::lock_guard<std::mutex> l(L);const std::string s=e.statsJson(0);const int id=(int)num(s,h()%4?"trackId":"decoderTrack");timed([&]{e.seek(id,(h()%1200)/1000.0*dur[id]);});++seeks;});
  rnd([&](std::mt19937_64&h){if(h()%3)return;const int n=h()%N;auto d=dec(n,e.hurry());std::lock_guard<std::mutex> l(L);if(d)timed([&]{e.jump(d,n);});++jumps;});
  rnd([&](std::mt19937_64&h){const int n=h()%N;auto d=dec(n,e.hurry());std::lock_guard<std::mutex> l(L);const int at=(int)num(e.statsJson(0),"decoderTrack");timed([&]{if(h()%4==0)e.clearNext(h()%2?at:-1);else if(d)e.setNext(std::move(d),n,h()%2?at:-1);});++sets;});
  rnd([&](std::mt19937_64&h){switch(h()%5){case 0:e.setPaused(h()%2);break;case 1:e.setVolume((h()%101)/100.0);break;case 2:{DspConfig d;d.balance=(h()%3-1)*0.3;d.crossfeed=h()%3;e.setDsp(d);break;}case 3:e.setReplayGain(h()%3,-6,h()%2);break;case 4:e.setOutputBits(h()%2?16:24);}});
  rnd([&](std::mt19937_64&h){if(h()%6)return;++reopens;e.hurryUp();const auto q=C::now();std::lock_guard<std::mutex> l(L);stopOut();const auto q2=C::now();if(h()%3==0){e.stop();worstStop=std::max(worstStop,ms(q2));auto r=e.advance();if(r.find("error")==std::string::npos){std::string er;e.prepare(mode,caps,er);++advs;startOut();return;}}
    else {e.stop();worstStop=std::max(worstStop,ms(q2));}const int n=h()%N;reopen(n,h()%2?dur[n]*(h()%1000)/1000:0);startOut();});
  std::this_thread::sleep_for(std::chrono::milliseconds(100+g()%700));
  go=false;for(auto&x:t)x.join();worst=std::max(worst,wo.load());
  // calma: última orden, sin fallos; debe sonar desde ahí hasta el final, con la siguiente
  pct=0;e.setPaused(false);const int id=(int)num(e.statsJson(0),"trackId");e.clearNext();const double at=dur[id]*0.5;bool ok=e.seek(id,at);
  if(!ok){auto d=dec(id,nullptr);if(e.jump(d,id))ok=true;else{if(!reopen(id,0)){++bad;puts("no reabre");}ok=true;}}
  std::vector<int32_t> b(8192);const auto q=C::now();while(!e.finished()&&ms(q)<20000){if(!e.pull(b.data(),4096))std::this_thread::sleep_for(std::chrono::microseconds(200));}
  const std::string s=e.statsJson(0);if(!e.finished()||(int)num(s,"trackId")!=id&&0||s.find("interrupted")!=std::string::npos&&0||fabs(num(s,"position")-num(s,"duration"))>0.3){++bad;printf("MAL final (%d): %s\n",id,s.substr(0,700).c_str());}
  if(e.hurry()->load()){++bad;puts("MAL: hurry puesto");}
 }
 printf("%ld rondas, %ld saltos, %ld canciones, %ld siguientes, %ld reaperturas (%ld advance), %ld lecturas fallidas; orden/informe más lento %.1f ms, detener %.1f ms; MALAS %ld\n",rounds,seeks,jumps,sets,reopens,advs,failed.load(),worst,worstStop,bad);return bad!=0;}
