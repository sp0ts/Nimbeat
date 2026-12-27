#include <fcntl.h>
#include <unistd.h>
#include <sys/syscall.h>
#include <sys/stat.h>
#include <cerrno>
#include <cstdio>
#include <cstring>
#include <string>
#include "decoder/Decoder.h"
using namespace nimbeat; static bool on; static ino_t I; static int f; static long from=262144;
extern "C" ssize_t pread(int fd,void*d,size_t n,off_t at){ struct stat s; if(on&&!fstat(fd,&s)&&s.st_ino==I){ if(at>=from){++f;errno=EIO;return -1;} if(at+(off_t)n>from)n=from-at;} return syscall(SYS_pread64,fd,d,n,at);}
int main(int c,char**v){ for(int i=1;i<c;++i){ struct stat s; stat(v[i],&s); I=s.st_ino; on=true; f=0; std::string e; int fd=open(v[i],O_RDONLY); auto d=openDecoder(fd,e); printf("%s:%s%d ",strrchr(v[i],'/')+1,d?"":"X",f); on=false; close(fd);} puts(""); }
