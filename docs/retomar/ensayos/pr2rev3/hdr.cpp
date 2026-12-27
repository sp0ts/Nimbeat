// cabeceras DSD: genera las mismas variantes y dice qué abre y cuánto entrega (con tope de tiempo)
#include <fcntl.h>
#include <unistd.h>
#include <signal.h>
#include <sys/wait.h>
#include <sys/resource.h>
#include <cstdio>
#include <cstring>
#include <random>
#include <string>
#include <vector>
#include "decoder/Decoder.h"
using namespace nimbeat; using V=std::vector<uint8_t>;
static uint64_t h(const V&v,size_t n){uint64_t x=1469598103934665603ull;for(size_t i=0;i<n;++i)x=(x^v[i])*1099511628211ull;return x;}
static void a4(V&v,const char*s){v.insert(v.end(),s,s+4);} static void be(V&v,uint64_t x,int n){while(n--)v.push_back(x>>(8*n));} static void le(V&v,uint64_t x,int n){for(int i=0;i<n;++i)v.push_back(x>>(8*i));}
static void one(const std::string&name,const V&v){
  char p[]="/tmp/claude-0/s/419623225895/scratchpad/pr2rev3/fz/hXXXXXX"; int fd=mkstemp(p); unlink(p); (void)!write(fd,v.data(),v.size()); fflush(stdout);
  pid_t c=fork(); if(!c){ alarm(4); std::string e; auto d=openDecoder(fd,e
#ifndef BASE
  ,nullptr
#endif
  ); if(!d){printf("%s: no abre (%s)\n",name.c_str(),e.c_str());fflush(stdout);_exit(0);} int ch=d->format().channels; V b(4096*(size_t)ch),all; size_t n,t=0; while(t<3000000&&(n=d->readDsd(b.data(),4096))){t+=n; if(all.size()<4000000) all.insert(all.end(),b.begin(),b.begin()+n*ch);} bool s=d->seek(1000); n=d->readDsd(b.data(),16); printf("%s: %uHz %dch total %llu entrega %zu %016llx salto %d %zu %02x\n",name.c_str(),d->format().sampleRate,ch,(unsigned long long)d->format().totalFrames,t,(unsigned long long)h(all,all.size()),s,n,n?b[0]:0); fflush(stdout); _exit(0);}
  int st; waitpid(c,&st,0); if(WIFSIGNALED(st)) printf("%s: SEÑAL %d\n",name.c_str(),WTERMSIG(st)); else if(WEXITSTATUS(st)) printf("%s: salida %d\n",name.c_str(),WEXITSTATUS(st)); close(fd);
}
struct DffO{int ch=2;size_t n=30001;const char*cmpr="DSD ";bool oddpad=true,id3=true,fver=true,dst=false;uint64_t frm=0,dsd=0;bool diin=false;bool chnlFirst=false;};
static V dff(const DffO&o){ V prop; a4(prop,"SND "); auto fs=[&]{a4(prop,"FS  ");be(prop,4,8);be(prop,2822400,4);}; auto cn=[&]{a4(prop,"CHNL");be(prop,2+4*o.ch,8);be(prop,o.ch,2);for(int i=0;i<o.ch;++i)a4(prop,"SLFT");}; if(o.chnlFirst){cn();fs();}else{fs();cn();} a4(prop,"CMPR"); be(prop,4+1+14,8); a4(prop,o.cmpr); prop.push_back(14); for(char c:std::string("not compressed"))prop.push_back(c); if(o.oddpad) prop.push_back(0); a4(prop,"ABSS");be(prop,8,8);be(prop,0,8);
 V b; a4(b,"DSD "); if(o.fver){a4(b,"FVER");be(b,4,8);be(b,0x01050000,4);} a4(b,"PROP");be(b,prop.size(),8);b.insert(b.end(),prop.begin(),prop.end()); if(o.diin){a4(b,"DIIN");be(b,7,8);for(int i=0;i<8;++i)b.push_back(i);} size_t bytes=o.n*o.ch; a4(b,o.dst?"DST ":"DSD "); be(b,o.dsd?o.dsd:bytes,8); std::mt19937 g(3); for(size_t i=0;i<bytes;++i)b.push_back(g()); if(bytes&1)b.push_back(0); if(o.id3){a4(b,"ID3 ");be(b,33,8);for(int i=0;i<34;++i)b.push_back('x');}
 V f; a4(f,"FRM8");be(f,o.frm?o.frm:b.size(),8);f.insert(f.end(),b.begin(),b.end());return f;}
static V dsf(int ch,size_t n,uint32_t bl,int bits,uint64_t fmtsz,uint64_t samples,bool id3,uint32_t rate=2822400){ V d; std::mt19937 g(4); for(size_t i=0;i<n;i+=bl)for(int c=0;c<ch;++c)for(size_t k=0;k<bl;++k)d.push_back(g()); V f; a4(f,"DSD ");le(f,28,8);le(f,28+fmtsz+12+d.size()+(id3?40:0),8);le(f,id3?28+fmtsz+12+d.size():0,8);a4(f,"fmt ");le(f,fmtsz,8);le(f,1,4);le(f,0,4);le(f,ch==6?7:ch,4);le(f,ch,4);le(f,rate,4);le(f,bits,4);le(f,samples,8);le(f,bl,4);le(f,0,4);for(uint64_t i=52;i<fmtsz;++i)f.push_back(0);a4(f,"data");le(f,12+d.size(),8);f.insert(f.end(),d.begin(),d.end());if(id3){f.insert(f.end(),{'I','D','3',3,0,0,0,0,0,30});f.resize(f.size()+30);}return f;}
int main(){
  signal(SIGPIPE,SIG_IGN);
  { DffO o; one("dff normal",dff(o)); for(int c:{1,2,3,5,6,8,9}){DffO q;q.ch=c;one("dff canales "+std::to_string(c),dff(q));} o.id3=false;one("dff sin id3",dff(o));o.oddpad=false;one("dff CMPR impar sin relleno",dff(o)); }
  {DffO o;o.cmpr="DST ";o.dst=true;one("dff DST",dff(o));o.dst=false;one("dff CMPR DST con DSD",dff(o));} {DffO o;o.diin=true;one("dff DIIN impar",dff(o));o.n=30000;o.ch=3;one("dff DIIN 3ch",dff(o));} {DffO o;o.fver=false;one("dff sin FVER",dff(o));o.chnlFirst=true;one("dff CHNL antes",dff(o));}
  for(uint64_t x:std::vector<uint64_t>{(uint64_t)1,(uint64_t)100,(uint64_t)160,(uint64_t)5000,(uint64_t)60300,~0ull,1ull<<62}){DffO o;o.frm=x;one("dff FRM8 dice "+std::to_string(x),dff(o));} for(uint64_t x:std::vector<uint64_t>{(uint64_t)2,(uint64_t)59999,(uint64_t)60003,(uint64_t)70000,~0ull,(1ull<<63)-1,1ull<<41}){DffO o;o.dsd=x;one("dff DSD dice "+std::to_string(x),dff(o));}
  for(int c:{1,2,3,5,6,8})one("dsf canales "+std::to_string(c),dsf(c,40000,4096,1,52,40000*8,true)); one("dsf msb",dsf(2,40000,4096,8,52,320000,false)); one("dsf bloque 1M",dsf(2,1<<20,1<<20,1,52,8<<20,false)); one("dsf bloque 1",dsf(2,5000,1,1,52,40000,false)); one("dsf bloque 1M+1",dsf(2,1<<20,(1<<20)+1,1,52,8<<20,false)); one("dsf fmt 60",dsf(2,40000,4096,1,60,320000,true)); one("dsf muestras impares",dsf(2,40000,4096,1,52,319997,true)); one("dsf muestras 0",dsf(2,40000,4096,1,52,0,true)); one("dsf muestras de mas",dsf(2,40000,4096,1,52,320000+4000*8,true)); one("dsf muestras enormes",dsf(2,40000,4096,1,52,~0ull,true)); one("dsf dsd512",dsf(2,40000,4096,1,52,320000,true,22579200)); one("dsf rate 0",dsf(2,40000,4096,1,52,320000,true,0));
  // azar: bytes cambiados en la cabecera
  std::mt19937_64 g(9); V a=dff({}),b=dsf(2,40000,4096,1,52,320000,true); for(int i=0;i<3000;++i){ V v=i&1?a:b; int k=1+g()%4; for(int j=0;j<k;++j){ static const uint8_t s[]={0,1,0x7f,0x80,0xff}; v[g()%(i&1?230:100)]= g()%2? s[g()%5]:g(); } if(g()%5==0) v.resize(1+g()%400); one("azar "+std::to_string(i),v);} }
