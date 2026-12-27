#include <fcntl.h>
#include <unistd.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <cerrno>
#include <cstdio>
#include <cstring>
#include <random>
#include <string>
#include <vector>
#include "engine/Transcoder.h"
#include "decoder/Decoder.h"
using namespace nimbeat; static bool on=false; static ino_t I; static long left_,k0,rd,failed; static int64_t from; 
extern "C" ssize_t pread(int fd,void*d,size_t n,off_t at){ if(on){struct stat s; if(!fstat(fd,&s)&&s.st_ino==I){ ++rd; bool bad= from<0? (rd>=k0&&left_>0):(at>=from&&left_>0); if(bad){--left_;++failed;errno=EIO;return -1;} if(from>=0&&left_>0&&at+(off_t)n>from)n=from-at; }} return syscall(SYS_pread64,fd,d,n,at);}
static long len(const std::string&p){int fd=open(p.c_str(),O_RDONLY); if(fd<0)return -1; std::string e; auto d=openDecoder(fd,e); close(fd); if(!d)return -2; std::vector<int32_t>b(4096*2); long t=0; while(size_t n=d->readPcm(b.data(),4096))t+=n; return t;}
int main(int c,char**v){ std::mt19937_64 g(atoi(v[1])); int N=atoi(v[2]); std::string O="/tmp/claude-0/s/419623225895/scratchpad/pr2rev3/fz/tr_out.flac"; int pub=0,rej=0,bad=0,over=0;
 for(int i=3;i<c;++i){ struct stat st; stat(v[i],&st); auto go=[&]{ unlink(O.c_str()); int fd=open(v[i],O_RDONLY); auto j=transcodeFile(fd,O,TranscodeTarget::Flac16,{},nullptr); close(fd); return j;}; on=false; go(); long good=len(O); if(good<0){printf("%s no convierte\n",v[i]);continue;}
  for(int k=0;k<N;++k){ I=st.st_ino; left_=(long[]){1,2,3,4,5,7,10,1000000}[g()%8]; k0=1+g()%20; from=g()%2?-1:(int64_t)(g()%st.st_size); rd=failed=0; long rn=left_,f0=from; on=true; auto j=go(); on=false; long n=len(O); bool err=j.find("\"error\"")!=std::string::npos; if(err){++rej; if(n!=-1){++bad;printf("%s: error y queda archivo\n",v[i]);} if(rn<=3&&f0>=0&&rn<2) {++over;printf("%s: rechaza con %ld fallos desde %ld: %s\n",v[i],rn,f0,j.c_str());}} else {++pub; if(n!=good&&!(n>good&&n<good+2048)){++bad;printf("%s: PUBLICA %ld de %ld (fallos %ld, k %ld, desde %ld)\n",v[i],n,good,rn,k0,f0);}} } }
 printf("publicadas %d, rechazadas %d, malas %d, rechazos con 1 fallo %d\n",pub,rej,bad,over);}
