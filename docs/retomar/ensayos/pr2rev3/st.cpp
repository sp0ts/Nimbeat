#include <fcntl.h>
#include <unistd.h>
#include <sys/syscall.h>
#include <sys/stat.h>
#include <atomic>
#include <cerrno>
#include <chrono>
#include <cstdio>
#include <mutex>
#include <random>
#include <string>
#include <thread>
#include <vector>
#include "engine/Engine.h"
using namespace nimbeat; static std::atomic<int> pct{0},left_{0},slow{0}; static std::atomic<unsigned> z{1};
extern "C" ssize_t pread(int fd,void*d,size_t n,off_t at){ unsigned r=z.fetch_add(0x9E3779B9u); r^=r>>15; r*=0x85ebca6bu; r^=r>>13; if((int)(r%100)<pct||left_>0){ if(left_>0)--left_; if(slow)std::this_thread::sleep_for(std::chrono::milliseconds(slow)); errno=EIO; return -1;} return syscall(SYS_pread64,fd,d,n,at);}
using C=std::chrono::steady_clock; static double ms(C::time_point t){return std::chrono::duration<double,std::milli>(C::now()-t).count();}
int main(int c,char**v){ std::mt19937_64 g(atoi(v[1])); int N=atoi(v[2]); std::vector<std::string> f(v+3,v+c); Engine e; std::mutex lock; int bad=0,ops=0; double worst=0; size_t full=0,incomplete=0;
 for(int it=0;it<N;++it){ pct=g()%3?g()%60:0; slow=g()%2?5:0; left_=0; const auto&p=f[g()%f.size()]; int fd=open(p.c_str(),O_RDONLY); std::string j; { e.hurryUp(); std::lock_guard<std::mutex> l(lock); j=e.openFile(fd,0);} close(fd); if(j.find("\"error\"")!=std::string::npos)continue; std::string er; if(!e.prepare(DsdMode::DoP,er))continue; int id=0;
  std::atomic<bool> go{true}; std::thread out([&]{std::vector<int32_t>b(4096);while(go){e.pull(b.data(),2048);std::this_thread::sleep_for(std::chrono::microseconds(300));}}); std::thread st([&]{while(go){std::lock_guard<std::mutex> l(lock); e.statsJson(0);}});
  int k=g()%8; for(int q=0;q<k;++q){ ++ops; if(g()%3){ e.seek(id,(g()%900)/100.0);} else { const auto&n=f[g()%f.size()]; int fd2=open(n.c_str(),O_RDONLY); std::string e2; auto d=openDecoder(fd2,e2,e.hurry()); close(fd2); if(d&&e.jump(d,id+1))++id; } std::this_thread::sleep_for(std::chrono::microseconds(g()%20000)); }
  auto t0=C::now(); e.hurryUp(); { std::lock_guard<std::mutex> l(lock); e.stop(); } worst=std::max(worst,ms(t0)); go=false; out.join(); st.join();
  // ¿quedó la prisa puesta? la canción siguiente, con tropiezos de 2 lecturas al sonar, tiene que salir entera
  if(it%4==0){ pct=0;slow=0; int fd3=open(f[0].c_str(),O_RDONLY); e.openFile(fd3,9); close(fd3); e.prepare(DsdMode::DoP,er); std::vector<int32_t>b(8192); size_t t=0; int z0=0; for(int w=0;w<60000&&!e.finished();++w){ if(++z0%25==0) left_=2; size_t n=e.pull(b.data(),4096); t+=n; if(!n)std::this_thread::sleep_for(std::chrono::microseconds(200)); } left_=0; full=std::max(full,t); if(!e.finished()||t!=(size_t)410130||e.statsJson(0).find("interrupted")!=std::string::npos){++bad; fprintf(stderr,"MAL it %d: %zu\n",it,t);} e.stop(); } }
 printf("%d órdenes, detener tardó como mucho %.0f ms, canción siguiente mala %d (%zu cuadros)\n",ops,worst,bad,full);}
