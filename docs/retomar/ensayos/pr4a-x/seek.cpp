#include "decoder/Decoder.h"
#include <fcntl.h>
#include <unistd.h>
#include <cstdio>
#include <cmath>
#include <vector>
using namespace nimbeat;
// señal: rampa lenta que permite saber la posición: muestra i = i (16 bit izq, L=i&0x7fff, R=i>>15)
int main(int argc,char**argv){
  for(int a=1;a<argc;++a){ 
    printf("%s\n",argv[a]);
    for(double frac: {0.1,0.3,0.5,0.7,0.9,0.98,0.995,1.0}) {
      int fd=open(argv[a],O_RDONLY); std::string e; auto d=openDecoder(fd,e); close(fd);
      if(!d){printf("  no abre %s\n",e.c_str());break;}
      auto&f=d->format(); std::vector<int32_t> b(8192*2); std::vector<uint8_t> q(8192*2); std::vector<float> fl(8192*2);
      auto rd=[&](size_t n){ return f.kind==StreamKind::Dsd? d->readDsd(q.data(),n): d->readsFloat()? d->readFloat(fl.data(),n): d->readPcm(b.data(),n);};
      for(int i=0;i<10;++i) rd(4096);
      uint64_t pos=(uint64_t)(f.totalFrames*frac);
      bool ok=d->seek(pos); size_t got=rd(1); long at=-1;
      if(got&&f.kind==StreamKind::Pcm&&!d->readsFloat()) at=(long)((uint32_t)b[0]>>16) | (long)((uint32_t)b[1]>>16)<<15;
      size_t rest=got; while(size_t n=rd(4096)) rest+=n;
      printf("  a %.3f pos %ld de %ld: %s, suena %ld, quedan %zu (tocaban %ld), corte %d %s\n",frac,(long)pos,(long)f.totalFrames,ok?"sí":"NO",at,rest,(long)(f.totalFrames-pos),(int)d->cut(),d->failure().c_str());
    }
  }
}
