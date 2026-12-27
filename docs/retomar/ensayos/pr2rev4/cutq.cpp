// Corte ya en la cola sin oírse; se salta sin red; se vacía la cola: no debe avisar ni terminar.
#include <fcntl.h>
#include <unistd.h>
#include <sys/syscall.h>
#include <atomic>
#include <cerrno>
#include <chrono>
#include <cstdio>
#include <string>
#include <thread>
#include <vector>
#include "engine/Engine.h"
using namespace nimbeat;static std::atomic<int64_t> from{1LL<<60};static std::atomic<bool> hang{false};
extern "C" ssize_t pread(int fd,void*d,size_t n,off_t at){if(at+(int64_t)n>from){while(hang)usleep(1000);errno=EIO;return -1;}return syscall(SYS_pread64,fd,d,n,at);}
int main(int c,char**v){int bad=0;for(int a=1;a<c;++a){Engine e;int fd=open(v[a],O_RDONLY);int64_t sz=lseek(fd,0,SEEK_END);e.openFile(fd,1);close(fd);std::string er;from=sz/3;e.prepare(DsdMode::DoP,er);std::vector<int32_t> b(8192);
 for(int i=0;i<200000&&e.statsJson(0).find("\"eof\":true")==std::string::npos;++i){e.pull(b.data(),256);usleep(200);}
 std::string s=e.statsJson(0);bool eof=s.find("\"eof\":true")!=std::string::npos,cut0=s.find("interrupted")!=std::string::npos;hang=true;bool ok=e.seek(1,9);usleep(20000);size_t n=0;while(size_t k=e.pull(b.data(),4096))n+=k;s=e.statsJson(0);bool cut=s.find("interrupted")!=std::string::npos;bool fin=e.finished();
 from=1LL<<60;hang=false;size_t m=0;for(int z=0;z<30000&&!e.finished();){size_t k=e.pull(b.data(),4096);m+=k;if(!k){++z;usleep(200);}}s=e.statsJson(0);
 printf("%s: eof %d aviso antes %d | salto %d, quedaban %zu, aviso %d fin %d | después %zu cuadros (%.2f s), aviso %d\n",v[a],eof,cut0,ok,n,cut,fin,m,m/(double)e.wire().sampleRate,s.find("interrupted")!=std::string::npos);bad+=cut||fin;}return bad;}
