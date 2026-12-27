#include <fcntl.h>
#include <unistd.h>
#include <sys/stat.h>
#include <cstdio>
#include <cstring>
#include <cmath>
#include <random>
#include <string>
#include <thread>
#include <vector>
#include "engine/Engine.h"
#include "engine/Transcoder.h"
using namespace nimbeat; using V=std::vector<uint8_t>;
static uint64_t H(const std::vector<int32_t>&v){uint64_t x=1469598103934665603ull;for(int32_t i:v)x=(x^(uint32_t)i)*1099511628211ull;return x;}
static bool play(int fd,double vol,std::vector<int32_t>&all,std::string&info,double seek=-1,bool rs=false){ Engine e; e.setVolume(vol); info=e.openFile(fd,1); if(info.find("\"error\"")!=std::string::npos) return false; if(seek>=0)e.seek(1,seek); std::string err; OutputCaps c; if(rs)c.rates={96000}; if(!e.prepare(DsdMode::DoP,c,err)){info=err;return false;} std::vector<int32_t> b(8192); all.clear(); int idle=0; while(!e.finished()&&idle<4000){ size_t n=e.pull(b.data(),4096); if(!n){++idle;std::this_thread::sleep_for(std::chrono::microseconds(500));} else idle=0; all.insert(all.end(),b.begin(),b.begin()+n*2);} return true;}
static V slurp(const char*p){V v;FILE*f=fopen(p,"rb");uint8_t b[65536];size_t n;while((n=fread(b,1,65536,f)))v.insert(v.end(),b,b+n);fclose(f);return v;}
int main(int c,char**v){ std::string mode=v[1];
 if(mode=="bits") for(int i=2;i<c;++i) for(double s:{-1.0,1.2345}){ std::vector<int32_t>a;std::string inf;int fd=open(v[i],O_RDONLY);bool ok=play(fd,1,a,inf,s);close(fd); printf("%s seek %.2f: %s %zu %016llx\n",strrchr(v[i],'/')+1,s,ok?"ok":inf.c_str(),a.size()/2,(unsigned long long)H(a)); }
 else { std::mt19937_64 g(atoi(v[2])); int N=atoi(v[3]); for(int i=4;i<c;++i){ V o=slurp(v[i]); double worst=0; int op=0; bool dsd=strstr(v[i],".ds"); if(dsd)continue; for(int k=0;k<N;++k){ V x=o; int m=1+g()%40; for(int j=0;j<m;++j){ size_t at=2000+g()%(x.size()-2000); int L=1+g()%(j%3?1:200); for(int q=0;q<L&&at+q<x.size();++q) x[at+q]=g()%4?g():x[at+q]^(1<<g()%8);} char p[]="/tmp/claude-0/s/419623225895/scratchpad/pr2rev3/fz/wXXXXXX"; int fd=mkstemp(p);unlink(p);(void)!write(fd,x.data(),x.size()); std::vector<int32_t>a;std::string inf; if(play(fd,0.01,a,inf,-1,k%3==2)){++op; for(int32_t s:a) worst=std::max(worst,std::fabs((double)s/2147483648.0)/0.01);} close(fd);} printf("%s: %d de %d abren, pico %.3f veces la barra\n",strrchr(v[i],'/')+1,op,N,worst);} }
}
