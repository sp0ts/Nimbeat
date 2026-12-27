#include <sys/stat.h>
#include <sys/syscall.h>
#include <fcntl.h>
#include <unistd.h>
#include <atomic>
#include <chrono>
#include <cstdio>
#include <cstring>
#include <thread>
#include <string>
#include <vector>
#include "engine/Engine.h"
using namespace nimbeat;
static std::atomic<ino_t> I{0}; static std::atomic<long> from{0},failed{0}; static std::atomic<int> slow{0};
extern "C" ssize_t pread(int fd, void* d, size_t n, off_t at){
  if(I){ struct stat st; if(fstat(fd,&st)==0&&st.st_ino==I){ if(at>=from){ ++failed; std::this_thread::sleep_for(std::chrono::milliseconds(slow)); errno=EIO; return -1;} if(at+(long)n>from) n=from-at; } }
  return syscall(SYS_pread64,fd,d,n,at);
}
using C=std::chrono::steady_clock; static double ms(C::time_point t){return std::chrono::duration<double,std::milli>(C::now()-t).count();}
int main(int c,char**v){
  for(int a=1;a<c;++a) for(int what=0;what<1;++what){
    struct stat st; stat(v[a],&st);
    Engine e; int fd=open(v[a],O_RDONLY); e.openFile(fd,1); close(fd); std::string err; OutputCaps caps; caps.dsdToPcm=false;
    if(!e.prepare(DsdMode::DoP,caps,err)){puts(err.c_str());continue;}
    std::atomic<bool> go{true}; std::thread out([&]{std::vector<int32_t>b(1024); while(go){ e.pull(b.data(),441); std::this_thread::sleep_for(std::chrono::milliseconds(10)); }});
    std::this_thread::sleep_for(std::chrono::milliseconds(200));
    from=st.st_size/2; slow=3000; failed=0; I=st.st_ino;
    double dur=st.st_size>0?9.3:0; if(strstr(v[a],".ds")) dur=1.98;
    e.seek(1,dur*0.8); std::this_thread::sleep_for(std::chrono::milliseconds(500));
    auto t0=C::now(); const char* w="";
    if(what==0){ w="2.o salto (hilo principal)"; e.seek(1,dur*0.1); }
    else if(what==1){ w="informe"; e.statsJson(0); }
    else if(what==2){ w="detener"; e.stop(); }
    else { w="hasta oir el 2.o salto"; e.seek(1,dur*0.1); std::vector<int32_t>x(1024); while(ms(t0)<2000){ auto s=e.statsJson(0); auto p=s.find("\"position\":"); double pos=atof(s.c_str()+p+11); if(pos>dur*0.1-0.01&&pos<dur*0.3&&s.find("\"buffered\":0")==std::string::npos)break; std::this_thread::sleep_for(std::chrono::milliseconds(5)); } }
    double t=ms(t0); long fl=failed; I=0; e.stop(); go=false; out.join();
    printf("%-10s %-28s %6.0f ms  = %4.1f lecturas (fallaron %ld)\n",strrchr(v[a],'/')+1,w,t,t/3000,fl);
  }
}
