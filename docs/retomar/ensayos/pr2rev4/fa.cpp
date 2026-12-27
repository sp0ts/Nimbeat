// Fallos pasajeros al abrir, a mitad y al saltar; un renglón por caso para comparar versiones.
#include <fcntl.h>
#include <unistd.h>
#include <sys/syscall.h>
#include <cerrno>
#include <cstdio>
#include <string>
#include <vector>
#include "engine/Engine.h"
using namespace nimbeat;static int nread=0,at0=-1,run=0;
extern "C" ssize_t pread(int fd,void*d,size_t n,off_t at){int k=++nread;if(at0>=0&&k>=at0&&k<at0+run){errno=EIO;return -1;}return syscall(SYS_pread64,fd,d,n,at);}
static long all(Decoder&d,uint64_t&h){std::vector<int32_t> b(8192);std::vector<uint8_t> q(8192);long t=0;h=1469598103934665603ull;const bool dsd=d.format().kind==StreamKind::Dsd;while(size_t n=dsd?d.readDsd(q.data(),4096):d.readPcm(b.data(),4096)){t+=n;const uint8_t*p=dsd?q.data():(uint8_t*)b.data();for(size_t i=0;i<n*(dsd?2:8);++i)h=(h^p[i])*1099511628211ull;}return t;}
int main(int c,char**v){for(int a=1;a<c;++a)for(int where=0;where<3;++where)for(int r=1;r<=5;++r)for(int k=0;k<14;++k){
 nread=0;at0=-1;run=r;int fd=open(v[a],O_RDONLY);std::string e;if(where==0)at0=k+1;auto d=openDecoder(fd,e);close(fd);long n=-1;uint64_t h=0;int cut=0;bool s=true;
 if(d){if(where==1){std::vector<int32_t> b(8192);std::vector<uint8_t> q(8192);if(d->format().kind==StreamKind::Dsd)d->readDsd(q.data(),4096);else d->readPcm(b.data(),4096);nread=0;at0=k*2+1;}
  if(where==2){nread=0;at0=k+1;s=d->seek(d->format().totalFrames*(1+k%7)/9&~7ull);}
  n=all(*d,h);
#ifndef V_base
  cut=(int)d->cut();
#endif
 }
 printf("%s %d %d %d %ld %016lx %d %d\n",v[a],where,r,k,n,h,cut,s);}}
