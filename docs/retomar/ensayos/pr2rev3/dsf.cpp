#include <sys/stat.h>
#include <sys/syscall.h>
#include <fcntl.h>
#include <unistd.h>
#include <cstdio>
#include <string>
#include <vector>
#include "decoder/Decoder.h"
using namespace nimbeat;
static bool on; static int left_; static long from;
extern "C" ssize_t pread(int fd, void* d, size_t n, off_t at){ if(on&&left_>0){ if(at>=from){--left_;errno=EIO;return -1;} if(at+(long)n>from)n=from-at;} return syscall(SYS_pread64,fd,d,n,at);}
int main(int,char**v){ for(int run:{1,3,9,10,12,40}){ std::vector<uint8_t> o[2]; std::string e; bool op=true;
 for(int p=0;p<2;++p){ on=false; int fd=open(v[1],O_RDONLY); auto d=openDecoder(fd,e
#ifndef BASE
 ,nullptr
#endif
 ); on=p; left_=run; from=262144*2; std::vector<uint8_t>b(8192); while(size_t n=d->readDsd(b.data(),4096)) o[p].insert(o[p].end(),b.begin(),b.begin()+n*2);} on=false;
 size_t pre=0; while(pre<o[1].size()&&o[0][pre]==o[1][pre])++pre;
 // después de la falla: ¿cuánto coincide con el original en algún corrimiento múltiplo de 8192 o igual posición?
 size_t half=o[1].size()*3/4, best=0; for(long sh=-60*8192;sh<=60*8192;sh+=8192){ size_t eq=0; for(size_t i=half;i<half+100000&&i<o[1].size();++i) if((long)i+sh>=0&&(size_t)(i+sh)<o[0].size()&&o[1][i]==o[0][i+sh])++eq; best=std::max(best,eq);}
 printf("fallos %d: entrega %zu de %zu; bueno hasta %zu; tras el corte coincide %.1f%%\n",run,o[1].size()/2,o[0].size()/2,pre/2,best/1000.0);}}
