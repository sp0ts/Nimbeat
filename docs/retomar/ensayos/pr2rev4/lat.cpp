// Salto normal: de pedirlo a que la salida reciba el primer cuadro nuevo (salida cada 2 ms) y silencio que se cuela.
#include <fcntl.h>
#include <unistd.h>
#include <algorithm>
#include <chrono>
#include <cstdio>
#include <random>
#include <sstream>
#include <string>
#include <thread>
#include <vector>
#define private public
#include "engine/Engine.h"
#undef private
using namespace nimbeat;using C=std::chrono::steady_clock;
int main(int c,char**v){for(int a=1;a<c;++a){std::mt19937 g(5);Engine e;int fd=open(v[a],O_RDONLY);e.openFile(fd,1);close(fd);std::string er;OutputCaps caps;caps.rates={48000,44100,88200,176400};e.prepare(DsdMode::DoP,caps,er);std::vector<int32_t> b(8192);const uint32_t R=e.wire().sampleRate;std::vector<double> L;long sil=0;double call=0;
 for(int k=0;k<250;++k){usleep(3000);auto t=C::now();if(!e.seek(1,(g()%800)/100.0))break;call=std::max(call,std::chrono::duration<double,std::milli>(C::now()-t).count());uint64_t silence=e.framesSilence_;
  auto nx=t;for(;;){bool f=e.flushPending_;e.pull(b.data(),R/500);if(f)break;nx+=std::chrono::milliseconds(2);std::this_thread::sleep_until(nx);}
  L.push_back(std::chrono::duration<double,std::milli>(C::now()-t).count());for(int i=0;i<10;++i){e.pull(b.data(),R/500);usleep(2000);}sil+=e.framesSilence_-silence;}
 std::sort(L.begin(),L.end());printf("%-10s n %zu p50 %.2f p90 %.2f máx %.2f ms; silencio por salto %.2f ms; llamada %.3f ms\n",v[a]+2,L.size(),L[L.size()/2],L[L.size()*9/10],L.back(),sil*1000.0/R/L.size(),call);}}
