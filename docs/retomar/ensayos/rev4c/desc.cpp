#include "output/UsbDescriptors.h"
#include <random>
#include <cstdio>
#include <functional>
#include <set>
#include <map>
using namespace nimbeat::usb;
int main(){ std::map<std::string,int> cnt; std::map<std::string,std::string> ex;
 for(int seed=0;seed<400000;++seed){ std::mt19937 g(seed); auto I=[&](int n){return (int)(g()%n);}; Device d; d.uac2=I(2); d.controlInterface=0;
  // árbol: IT usb 1, (IT usb 2), (mic 3); unidades 10..; salidas 30..
  std::vector<uint8_t> ids{1}; auto ent=[&](Entity::Kind k,int id,int type,std::vector<uint8_t> s){Entity e; e.kind=k;e.control=0;e.id=id;e.type=type;e.sources=s; d.entities.push_back(e);};
  ent(Entity::Input,1,0x0101,{}); if(I(4)==0){ent(Entity::Input,2,0x0101,{});ids.push_back(2);} if(I(2)){ent(Entity::Input,3,0x0201,{});ids.push_back(3);}
  int n=I(5); std::set<int> vol; for(int k=0;k<n;++k){ int id=10+k; bool mix=I(4)==0; std::vector<uint8_t> s{ids[I(ids.size())]}; if(mix) s.push_back(ids[I(ids.size())]); ent(Entity::Unit,id,0,s); if(!mix&&I(5)){ FeatureUnit f; f.control=0;f.id=id; int kind=I(3); uint32_t V=d.uac2?0xC:2; f.controls= kind==0?std::vector<uint32_t>{V,0,0}:kind==1?std::vector<uint32_t>{0,V,V}:std::vector<uint32_t>{0,V,0}; d.featureUnits.push_back(f); if(kind<2) vol.insert(id);} ids.push_back(id);}
  int outs=1+I(3); for(int k=0;k<outs;++k) ent(Entity::Output,30+k,I(4)==0?0x0605:(I(2)?0x0301:0x0302),{ids[I(ids.size())]}); if(I(2)) ent(Entity::Output,40,0x0101,{ids[I(ids.size())]});
  AltSetting a; a.uac2=d.uac2;a.channels=2;a.terminalLink=1;a.control=0;a.hasData=true; d.alts.push_back(a);
  auto res=playbackVolumes(d,a);
  // qué unidades manda la app: por salida, la primera (todas abren)
  std::set<int> used; for(auto&o:res){ bool have=false; for(auto&u:o.units) have|=used.count(u.id); if(!have&&!o.units.empty()) used.insert(o.units[0].id);}
  std::map<int,const Entity*> by; for(auto&e:d.entities) by[e.id]=&e;
  // ¿llega la música a la salida por un camino que no pasa por ninguna usada (o ninguna disponible)?
  std::function<bool(int,const std::set<int>&)> leak=[&](int id,const std::set<int>&s)->bool{ if(id==1) return true; if(s.count(id)) return false; for(int x:by[id]->sources) if(leak(x,s)) return true; return false;};
  std::function<bool(int)> tree=[&](int id)->bool{ auto*e=by[id]; if(e->sources.size()>1&&e->sources[0]!=e->sources[1]) return false; for(int x:e->sources) if(!tree(x)) return false; return true;};
  bool offered=!used.empty(), leaks=false, can=true, any=false, simple=true, wrong=false;
  for(auto&e:d.entities) if(e.kind==Entity::Output&&!e.usb()){ if(!leak(e.id,{})) continue; simple&=tree(e.id); if(e.digital()) continue; any=true; if(leak(e.id,used)) leaks=true; if(leak(e.id,vol)) can=false; }
  for(int u:used) if(!leak(u,{})) wrong=true;
  std::string k; if(wrong) k="manda una unidad por la que no pasa la música"; else if(offered&&leaks) k=std::string("ofrece y una analógica queda sin gobernar")+(simple?" (sin mezcladores)":" (con mezclador/selector)"); else if(!offered&&any&&can) k=std::string("no ofrece y podía")+(simple?" (sin mezcladores)":" (con mezclador)"); else k=offered?"ofrece bien":"no ofrece bien";
  cnt[k]++; if(!ex.count(k)){ std::string s; for(auto&e:d.entities){ s+=std::to_string(e.id)+(vol.count(e.id)?"v":"")+(e.kind==Entity::Output?(e.usb()?"[usb]":e.digital()?"[dig]":"[ana]"):"")+"<-"; for(int x:e.sources)s+=std::to_string(x)+","; s+=" ";} s+=" usa:"; for(int u:used)s+=std::to_string(u)+" "; ex[k]=s; }
 }
 for(auto&[k,n]:cnt) printf("%7d %s  ej: %s\n",n,k.c_str(),ex[k].c_str()); }
