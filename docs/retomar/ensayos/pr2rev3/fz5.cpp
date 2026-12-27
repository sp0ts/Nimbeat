// Ensayo propio: mismo guion y mismos fallos en base, prev y head.
#include <sys/stat.h>
#include <sys/syscall.h>
#include <fcntl.h>
#include <unistd.h>
#include <atomic>
#include <cstdio>
#include <cstring>
#include <random>
#include <string>
#include <vector>
#include <cerrno>
#include <chrono>
#include "decoder/Decoder.h"
using namespace nimbeat;
namespace nimbeat { std::unique_ptr<Decoder> openDecoder(int, std::string&
#ifndef BASE
, const std::atomic<bool>*
#endif
); }
static dev_t D; static ino_t I; static bool on=false;
static long reads, failed;
static int mode;            // 1: por cuenta (corte de red desde la lectura k); 2: zona; 3: desde un punto hasta el final (lo ya bajado sigue)
static long k0, run_, left_; static int64_t from, to_; static int err_; static std::vector<int> need; static int GR=65536;
extern "C" ssize_t pread(int fd, void* d, size_t n, off_t at){
  if(on){ struct stat st; if(fstat(fd,&st)==0 && st.st_ino==I && st.st_dev==D){
    ++reads;
    bool bad=false;
    if(mode==1) bad = reads>=k0 && failed<run_;
    else if(mode==2||mode==3){
      if(left_>0 && at>=from && at<to_) bad=true;
      else if(left_>0 && at<from && at+(off_t)n>from) n=from-at;
    }
    if(mode==5){ size_t b=at/GR; for(size_t q=b;q<need.size()&&(int64_t)(q*GR)<at+(off_t)n;++q) if(need[q]>0){ if(q==b){--need[q];bad=true;} else n=q*GR-at; break; } }
    if(bad){ ++failed; if(mode!=1) --left_; errno=err_; return -1; }
  }}
  return syscall(SYS_pread64,fd,d,n,at);
}
int main(int c,char**v){
  // fz lista semilla n
  std::vector<std::string> files; for(int i=3;i<c;++i) files.push_back(v[i]);
  unsigned seed=atoi(v[1]); int N=atoi(v[2]);
  for(auto&f:files){
    struct stat st; stat(f.c_str(),&st);
    // corrida limpia para saber duración
    std::string e; int fd=open(f.c_str(),O_RDONLY); auto d0=openDecoder(fd,e
#ifndef BASE
      ,nullptr
#endif
    ); close(fd); if(!d0){printf("%s noabre\n",f.c_str());continue;}
    const bool dsd=d0->format().kind==StreamKind::Dsd; const int ch=d0->format().channels;
    uint64_t total=0; { std::vector<int32_t>b(4096*ch); std::vector<uint8_t>bb(4096*ch); while(size_t n=dsd?d0->readDsd(bb.data(),4096):d0->readPcm(b.data(),4096)) total+=n; }
    d0.reset();
    std::mt19937_64 g(seed*1000003ull+std::hash<std::string>{}(f));
    for(int it=0;it<N;++it){
      auto R=[&](uint64_t m){return g()%m;};
      const int nseek=R(3); uint64_t sk[2]={R(total),R(total)}, rd[3]={R(3)?R(total/2):0,R(total/3),0};
      const int armAt=R(2+nseek);  // 0 al abrir, 1 tras abrir, 2 tras la primera lectura / antes del 1er salto...
      const int md=5; const int qq=5+R(60), cm=1+R(4); const uint64_t hs=g(); auto fill=[&]{ std::mt19937_64 z(hs); GR=(hs&1)?65536:262144; need.assign((size_t)st.st_size/GR+1,0); for(auto&x:need) if((int)(z()%100)<qq) x=1+z()%cm; }; const long runs[]={1,2,3,4,5,6,8,10,12,1000000}; const long rn=runs[R(10)];
      const long kk=1+R(armAt==0?14:8); const int64_t fr=R(4)==0?st.st_size-1-R(std::min<int64_t>(st.st_size-1,70000)):R(st.st_size);
      const int64_t wd=(int64_t[]){512,4096,65536,262144}[R(4)]; const int er=(int[]){EIO,EIO,EAGAIN,ETIMEDOUT}[R(4)];
      std::vector<int32_t> out[2]; std::string cut[2]; bool opened[2]={0,0}; long fl=0,rds=0; std::string sr;
      for(int p=0;p<2;++p){ // 0 limpia, 1 con fallos
        on=false; auto arm=[&]{ if(!p) return; I=st.st_ino;D=st.st_dev; fill(); mode=md; reads=failed=0;k0=kk;run_=left_=rn;from=fr;to_=md==3?INT64_MAX:fr+wd;err_=er;on=true; };
        if(armAt==0) arm();
        std::string e; int fd=open(f.c_str(),O_RDONLY); auto d=openDecoder(fd,e
#ifndef BASE
        ,nullptr
#endif
        ); close(fd);
        if(d){ opened[p]=true; if(armAt==1) arm();
          std::vector<int32_t>b(4096*ch); std::vector<uint8_t>bb(4096*ch);
          auto rdn=[&](uint64_t m){ out[p].clear(); for(uint64_t k=0;k<m;){ size_t w=std::min<uint64_t>(4096,m-k); size_t n=dsd?d->readDsd(bb.data(),w):d->readPcm(b.data(),w); if(!n)break; if(dsd) out[p].insert(out[p].end(),bb.begin(),bb.begin()+n*ch); else out[p].insert(out[p].end(),b.begin(),b.begin()+n*ch); k+=n; } };
          for(int s=0;s<nseek;++s){ rdn(rd[s]); if(armAt==2+s) arm(); bool r=d->seek(sk[s]); if(p) sr+=r?'1':'0'; }
          rdn(UINT64_MAX);
#ifndef BASE
          cut[p]=d->cut()==Cut::None?"-":d->cut()==Cut::Read?"R":"S";
#else
          cut[p]="-";
#endif
        } else cut[p]="X";
        if(p){fl=failed;rds=reads;} on=false;
      }
      // cuántas muestras correctas (prefijo, y alineado por el final)
      size_t pre=0,m=std::min(out[0].size(),out[1].size());
      const size_t skip=std::min<size_t>(m,8192*ch); // el primer bloque tras un salto puede variar con pérdida
      const bool lossy=!dsd&&nseek>0; pre=lossy?skip:0; while(pre<m && out[0][pre]==out[1][pre])++pre;
      const int same= pre==m && out[0].size()==out[1].size();
      printf("%s|%d|md%d run%d q%d zz%ld k%ld arm%d ns%d from%lld wd%lld e%d|%d|%zu|%zu|%zu|%d|%s|%s|%ld|%ld|%s\n",strrchr(f.c_str(),'/')+1,it,md,cm,qq,rn,kk,armAt,nseek,(long long)fr,(long long)(md==3?-1:wd),er,(int)opened[1],out[0].size()/ch,out[1].size()/ch,pre/ch,same,cut[0].c_str(),cut[1].c_str(),fl,rds,sr.c_str());
    }
  }
}
