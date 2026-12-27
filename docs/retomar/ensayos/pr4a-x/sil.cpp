#include "engine/Engine.h"
#include <fcntl.h>
#include <cstdio>
#include <thread>
using namespace nimbeat;
int main(int c,char**v){ Engine e; int fd=open(v[1],O_RDONLY); e.openFile(fd,1); std::string s; e.setVolume(0); e.prepare(DsdMode::DoP,s); std::vector<int32_t> b(96000); size_t nz=0,n=0; for(int i=0;i<150;i++){ size_t g=e.pull(b.data(),2048); n+=g*2; for(size_t k=0;k<g*2;k++) nz+=b[k]!=0; std::this_thread::sleep_for(std::chrono::milliseconds(5));} printf("%zu de %zu distintas de cero\n",nz,n);}
