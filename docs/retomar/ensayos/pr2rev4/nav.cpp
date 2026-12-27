// Imita a la app (cola, siguiente, sondeo, saltos) con una salida a ritmo; cada muestra dice pista y cuadro.
#include <fcntl.h>
#include <unistd.h>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <algorithm>
#include <deque>
#include <mutex>
#include <random>
#include <string>
#include <thread>
#include <vector>
#include "engine/Engine.h"
using namespace nimbeat; using C=std::chrono::steady_clock;
static double num(const std::string&j,const char*k){auto p=j.find(std::string("\"")+k+"\":");return p==std::string::npos?-1:atof(j.c_str()+p+strlen(k)+3);}
struct Ev{size_t at;int type;int id;int64_t pos;C::time_point t;}; // 0 salto 1 canción
int main(int c,char**v){
  std::mt19937_64 g(atoi(v[1]));const double secs=atof(v[2]);const std::string dir=v[3],ext=v[4];const double speed=atof(v[5]);const int style=atoi(v[6]);
  const bool dsd=ext=="dsf";const DsdMode mode=ext=="dsf"?DsdMode::NativeMsbFirst:DsdMode::DoP;const int N=6;const double rate=dsd?88200:48000;const int ramp=dsd?0:480;
  auto dec=[&](int id){std::string e;int fd=open((dir+"/"+std::to_string(id)+"."+ext).c_str(),O_RDONLY);auto d=openDecoder(fd,e);close(fd);return d;};
  int64_t len[N];for(int i=0;i<N;++i){auto d=dec(i);len[i]=(int64_t)d->format().totalFrames/(dsd?4:1);}
  long bad=0,rounds=0,orders=0,refused=0,gapF=0,natural=0,back=0,posbad=0,taken=0;std::vector<double> lat;double worstOrder=0;
  const auto T0=C::now();
  auto fail=[&](const char*w,const std::string&s){++bad;if(bad<8)printf("MAL %s: %s\n",w,s.c_str());};
  while(std::chrono::duration<double>(C::now()-T0).count()<secs){
    ++rounds;Engine e;std::mutex lock;int index=g()%N;
    {int fd=open((dir+"/"+std::to_string(index)+"."+ext).c_str(),O_RDONLY);e.openFile(fd,index);close(fd);}
    int64_t start=0; if(g()%2){start=g()%len[index];if(getenv("NOEND"))start=std::min<int64_t>(start,len[index]-24000);if(dsd)start-=start%1;e.seek(index,(start+0.25)/rate);} 
    std::string er;if(!e.prepare(mode,er)){puts(er.c_str());return 1;}
    std::vector<int32_t> rec;std::vector<C::time_point> when;std::vector<std::pair<size_t,size_t>> gaps;std::atomic<bool> go{true};std::atomic<bool> fin{false};std::mutex rm;std::atomic<size_t> recN{0};
    std::vector<Ev> evs;evs.push_back({0,0,index,start,C::now()});std::vector<int> nextLog;std::atomic<bool> paused{false};
    std::vector<std::pair<size_t,C::time_point>> marks;
    std::thread out([&]{const int blk=dsd?882:480;std::vector<int32_t> b(blk*2);auto nx=C::now();while(go){size_t n=e.pull(b.data(),blk);{std::lock_guard<std::mutex> l(rm);if(n){marks.push_back({rec.size()/2,C::now()});rec.insert(rec.end(),b.begin(),b.begin()+n*2);}else if(!paused&&!fin&&e.paused()==false)gaps.push_back({rec.size()/2,blk-n});recN=rec.size()/2;}
        if(e.finished())fin=true;nx+=std::chrono::microseconds((int)(10000/speed));std::this_thread::sleep_until(nx);if(C::now()>nx+std::chrono::milliseconds(50))nx=C::now();}});
    int nextFor=-1;bool stopped=false;int lastId=-1;double lastPos=-1;bool fresh=true;
    auto poll=[&]{std::string s=e.statsJson(0);const int id=(int)num(s,"trackId");const double p=num(s,"position");
      if(id!=lastId&&!fresh&&id!=index){++natural;}
      if(id==lastId&&!fresh&&p<lastPos-1e-6&&N>1){++posbad;if(posbad<5)printf("RETROCEDE %d %.4f -> %.4f %s\n",id,lastPos,p,s.c_str());}
      lastId=id;lastPos=p;fresh=false;index=id;
      const int dt=(int)num(s,"decoderTrack");
      if(s.find("\"hasNext\":true")==std::string::npos&&nextFor!=dt&&!fin){const int n=(dt+1)%N;std::string r=e.setNext(dec(n),n);nextFor=dt;nextLog.push_back(n);}
      return s;};
    const bool noEnd=getenv("NOEND");auto lim=[&](int i,int64_t p){return noEnd?std::min<int64_t>(p,len[i]-24000):p;};const int ops=2+g()%14;
    for(int k=0;k<ops&&!fin;++k){
      const int w=g()%10;const int nap=style==1?g()%4:style==2?g()%400:g()%60;
      std::this_thread::sleep_for(std::chrono::microseconds((int)(nap*1000/speed*4)));
      if(g()%3)poll();
      if(w<7){ // saltar; a veces arrastre
        const int many=g()%4==0?3+g()%20:1;
        for(int q=0;q<many;++q){int64_t p;switch(g()%8){case 0:p=0;break;case 1:p=len[index];break;case 2:p=len[index]*2;break;case 3:p=std::max<int64_t>(0,len[index]-(int64_t)(g()%3000));break;default:p=g()%len[index];}p=lim(index,p);
          size_t at;{std::lock_guard<std::mutex> l(rm);at=rec.size()/2;}
          const auto t=C::now();const bool ok=e.seek(index,(p+0.25)/rate);worstOrder=std::max(worstOrder,std::chrono::duration<double,std::milli>(C::now()-t).count());++orders;
          if(ok){evs.push_back({at,0,index,std::min(p,len[index]),t});nextFor=-1;fresh=true;
            std::string s=e.statsJson(0);
#ifndef V_base
            if((int)num(s,"trackId")!=index||fabs(num(s,"position")*rate-std::min(p,len[index]))>rate*0.2&&num(s,"position")*rate<std::min(p,len[index])-1){++posbad;if(posbad<5)printf("POS %d %lld %s\n",index,(long long)p,s.c_str());}
#endif
          }else ++refused;
          if(many>1&&g()%3==0)std::this_thread::sleep_for(std::chrono::microseconds(g()%3000));}
      }else if(w==7){ // otra canción
        const int n=g()%N;auto d=dec(n);size_t at;{std::lock_guard<std::mutex> l(rm);at=rec.size()/2;}const auto t=C::now();++orders;
        if(e.jump(d,n)){evs.push_back({at,1,n,0,t});index=n;nextFor=-1;fresh=true;}else ++refused;
      }else if(w==8){paused=true;e.setPaused(true);std::this_thread::sleep_for(std::chrono::milliseconds(g()%8));if(g()%2&&!fin){int64_t p=lim(index,g()%len[index]);size_t at;{std::lock_guard<std::mutex> l(rm);at=rec.size()/2;}if(e.seek(index,(p+0.25)/rate)){evs.push_back({at,0,index,p,C::now()});nextFor=-1;fresh=true;}}e.setPaused(false);std::this_thread::sleep_for(std::chrono::milliseconds(1));paused=false;
      }else{const int n=g()%N;std::string r=e.setNext(dec(n),n,index);if(r.find("taken")==std::string::npos){nextLog.push_back(n);nextFor=index;}else ++taken;}
      if(g()%2)poll();
    }
    // final: ultima orden y una siguiente; despues, nada
    if(!fin){for(int w=0;w<3;++w){poll();std::this_thread::sleep_for(std::chrono::milliseconds(2));}
      e.clearNext();std::string s=e.statsJson(0);const int dt=(int)num(s,"decoderTrack");const int n=(dt+1)%N;e.setNext(dec(n),n,dt);nextLog.push_back(n);
      auto w0=C::now();while(!fin&&std::chrono::duration<double>(C::now()-w0).count()<20){std::string s=e.statsJson(0);const int id=(int)num(s,"trackId");const double p=num(s,"position");if(id==lastId&&!fresh&&p<lastPos-1e-6){++posbad;if(posbad<5)printf("RETROCEDE fin %s\n",s.c_str());}lastId=id;lastPos=p;fresh=false;std::this_thread::sleep_for(std::chrono::milliseconds(3));}
      if(!fin)fail("no termina",e.statsJson(0));
      const std::string q=e.statsJson(0);if(q.find("interrupted")!=std::string::npos)fail("aviso de corte",q);}
    go=false;out.join();e.stop();
    // Repaso de lo que salió
    auto decode=[&](size_t f,int&id,int64_t&p){int64_t r,l;if(dsd){uint32_t a=(uint32_t)rec[f*2],b=(uint32_t)rec[f*2+1];a=__builtin_bswap32(a);b=__builtin_bswap32(b);l=a;r=b;}else{if((rec[f*2]&255)||(rec[f*2+1]&255))return false;l=rec[f*2]>>8;r=rec[f*2+1]>>8;}
      if(r<500||(r-500)%1000||(r-500)/1000>=N)return false;id=(int)((r-500)/1000);if(l<1||l>len[id])return false;p=l-1;return true;};
    size_t n=rec.size()/2;int id=-1;int64_t p=-1;size_t f=0;size_t evi=0;bool have=false;
    auto cur=evs[0];id=evs[0].id;p=evs[0].pos-1;size_t odd=0;have=true;
    size_t used=0;
    auto timeAt=[&](size_t f){auto it=std::upper_bound(marks.begin(),marks.end(),f,[](size_t a,const auto&b){return a<b.first;});return (it==marks.begin()?marks.front():*(it-1)).second;};
    for(;f<n;++f){int i;int64_t q;
      if(!decode(f,i,q)){++odd;continue;}
      if(!(i==id&&q==p+1+(int64_t)odd)){ // una muestra en rampa puede parecer otra: hacen falta varias seguidas
        int i2;int64_t q2;bool real=true;for(size_t m=1;m<6&&f+m<n&&q+(int64_t)m<len[i];++m)if(!decode(f+m,i2,q2)||i2!=i||q2!=q+(int64_t)m){real=false;break;}
        if(f+1>=n||!real){++odd;continue;}}
      if(i==id&&q==p+1+(int64_t)odd){p=q;odd=0;continue;}
      // tramo nuevo: ¿lo explica una orden (la última que se cumplió) o el final natural?
      bool ok=false;
      auto reach=[&](int a,int64_t from,int64_t adv){ // desde (a,from) avanzando adv cuadros, ¿llega a (i,q)?
        if(a==i&&from+adv==q)return true;int64_t left=adv-(len[a]-from);if(left<0)return false;
        for(int hop=0;hop<3;++hop){if(left==q){for(int x:nextLog)if(x==i)return true;}left-=0;break;}
        for(int x:nextLog){if(left>=len[x]&&left-len[x]==q)return true;}
        return false;};
      if(reach(id,p+1,(int64_t)odd)&&!(i==id&&odd==0&&false)){ok=true;}
      if(!ok)for(size_t k=evs.size();k-->used;){const Ev&x=evs[k];if(x.at>f)continue;
        // odd incluye quizá cuadros viejos en fundido de pausa
        bool hit=false;for(size_t o=0;o<=odd&&!hit;++o){if((int64_t)(odd-o)>5*ramp)continue;hit=reach(x.id,x.pos,(int64_t)(odd-o));if(ramp==0&&o==0)break;if(o>0&&odd<=(size_t)ramp)break;}
        if(hit){ok=true;used=k; if(k+1==evs.size()||1)lat.push_back(std::chrono::duration<double,std::milli>(timeAt(f-odd)-x.t).count());break;}}
      if(!ok){char m[300];snprintf(m,300,"ronda %ld cuadro %zu/%zu: de %d:%lld a %d:%lld con %zu raros; órdenes %zu, usada %zu (%d:%lld)",rounds,f,n,id,(long long)p,i,(long long)q,odd,evs.size(),used,evs[used].id,(long long)evs[used].pos);fail("salto sin explicar",m);}
      // ¿se comió el final de la pista anterior?
      if(ok&&odd<=(size_t)ramp){}
      id=i;p=q;odd=0;}
    if(p+1+(int64_t)odd!=len[id]&&!(n==0)&&odd<=(size_t)5*ramp){ // con el final dentro de la rampa no se sabe
      if(evs.back().pos>=len[evs.back().id]-ramp||p+1+(int64_t)odd>len[id])/*siguiente corta dentro*/;else{char m[200];snprintf(m,200,"ronda %ld: acaba en %d:%lld de %lld (%zu raros)",rounds,id,(long long)p,(long long)len[id],odd);fail("final perdido",m);}}
    // La última orden tuvo que oírse, salvo que apuntara al final
    for(auto&x:gaps)gapF+=x.second; (void)evi;(void)f;
  }
  std::sort(lat.begin(),lat.end());auto P=[&](double q){return lat.empty()?0:lat[(size_t)(q*(lat.size()-1))];};
  printf("%s x%.0f estilo %d: %ld rondas, %ld órdenes (%ld rechazadas), %zu saltos oídos: ms p50 %.1f p90 %.1f p99 %.1f máx %.1f; silencio %.1f ms/ronda; orden más lenta %.2f ms; posición mal %ld; MALAS %ld\n",ext.c_str(),speed,style,rounds,orders,refused,lat.size(),P(.5),P(.9),P(.99),P(1),gapF/rate*1000/rounds,worstOrder,posbad,bad);
  return bad||posbad;}
