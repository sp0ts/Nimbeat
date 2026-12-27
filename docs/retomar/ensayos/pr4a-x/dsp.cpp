#include "engine/Dsp.h"
#include <chrono>
#include <cstdio>
#include <vector>
#include <algorithm>
#include <cmath>
using namespace nimbeat; using C=std::chrono::steady_clock;
static double us(C::time_point a){return std::chrono::duration<double,std::micro>(C::now()-a).count();}
int main(){
  for(uint32_t rate:{48000u,384000u}) for(int bands:{10,32}){
    Dsp d; DspConfig c; c.eqOn=true; c.preampDb=-3; c.crossfeed=2; c.bands=bands;
    for(int i=0;i<bands;i++){ c.band[i]={(EqType)(i%3),30.0*std::pow(1.2,i),3.0+i*0.1,1.0}; }
    std::vector<double> up,pr,pf; std::vector<double> buf(2048,0.1);
    size_t block=rate/500; // 2 ms: una transferencia USB
    d.set(c); d.update(rate);
    for(int k=0;k<20000;k++){ c.band[k%bands].gainDb=1+(k%50)*0.1; d.set(c); auto t=C::now(); d.update(rate); up.push_back(us(t));
      double cost=0; size_t left=block; t=C::now(); while(left){size_t n=std::min<size_t>(left,1024); d.process(buf.data(),n,2); left-=n;} pf.push_back(us(t));
      for(auto&x:buf) x=0.1; }
    // sin cambios
    for(int k=0;k<100;k++){ size_t n=std::min<size_t>(1024,block); d.process(buf.data(),n,2);} 
    for(int k=0;k<20000;k++){ d.update(rate); size_t left=block; auto t=C::now(); while(left){size_t n=std::min<size_t>(left,1024); d.process(buf.data(),n,2); left-=n;} pr.push_back(us(t)); for(auto&x:buf) x=0.1; }
    auto q=[](std::vector<double>&v,double p){ std::sort(v.begin(),v.end()); return v[(size_t)(p*(v.size()-1))]; };
    printf("%6u Hz %2d bandas: update p50 %.1f p99 %.1f max %.1f us | filtrar 2 ms: %.1f (fundiendo %.1f, p99 %.1f) us\n",rate,bands,q(up,.5),q(up,.99),q(up,1),q(pr,.5),q(pf,.5),q(pf,.99));
  }
}
