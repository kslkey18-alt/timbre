// Runs AOSP's own DPFrequency engine on raw float32 stereo. usage: dpbench cfg in.f32 out.f32 rate
// cfg (text): arch durMs preN mbcN postN limiter ; ch <c> in <gain> ; pre <c> <i> <en> <hz> <db> ; post ...; mbc <c> <i> <en> <hz> att rel ratio thr knee ng exp pre post ; lim <c> <en> link att rel ratio thr post
#include "DPFrequency.h"
#include <fstream>
#include <sstream>
#include <iostream>
#include <sys/param.h>
using namespace dp_fx;
int main(int argc,char**argv){
  std::ifstream c(argv[1]); std::string line; DPFrequency dp; int rate=atoi(argv[4]);
  bool pre=0,mbc=0,post=0,lim=0;
  while(std::getline(c,line)){ std::istringstream s(line); std::string k; s>>k; if(k.empty()||k[0]=='#')continue;
    if(k=="arch"){ float ms;int p,m,q,l; s>>ms>>p>>m>>q>>l; pre=p;mbc=m;post=q;lim=l;
      dp.init(2,p>0,p,m>0,m,q>0,q,l);
      int block=ms*rate/1000.0f; if(block<8)block=8; else if(!powerof2(block)) block=1<<(32-__builtin_clz(block));
      dp.configure(block,block>>1,rate); fprintf(stderr,"block %d\n",block);
      for(int ch=0;ch<2;ch++){auto*x=dp.getChannel(ch); if(p)x->getPreEq()->setEnabled(true); if(m)x->getMbc()->setEnabled(true); if(q)x->getPostEq()->setEnabled(true);} }
    else if(k=="in"){int ch;float g;s>>ch>>g;dp.getChannel(ch)->setInputGain(g);}
    else if(k=="pre"||k=="post"){int ch,i,e;float hz,db;s>>ch>>i>>e>>hz>>db;DPEqBand b;b.init(e,hz,db);auto*x=dp.getChannel(ch);(k=="pre"?x->getPreEq():x->getPostEq())->setBand(i,b);}
    else if(k=="mbc"){int ch,i,e;float v[11];s>>ch>>i>>e;for(float&f:v)s>>f;DPMbcBand b;b.init(e,v[0],v[1],v[2],v[3],v[4],v[5],v[6],v[7],v[8],v[9]);dp.getChannel(ch)->getMbc()->setBand(i,b);}
    else if(k=="lim"){int ch,e,g;float a,r,ra,t,p;s>>ch>>e>>g>>a>>r>>ra>>t>>p;DPLimiter l;l.init(lim,e,g,a,r,ra,t,p);dp.getChannel(ch)->setLimiter(l);}
    else {std::cerr<<"bad "<<line<<"\n";return 2;}
    if(!s&&!s.eof()){std::cerr<<"parse "<<line<<"\n";return 2;}
  }
  std::ifstream in(argv[2],std::ios::binary); std::ofstream out(argv[3],std::ios::binary);
  const int F=960; std::vector<float> a(F*2),b(F*2);
  for(;;){ in.read((char*)a.data(),a.size()*4); size_t n=in.gcount()/4; if(!n)break; std::fill(a.begin()+n,a.end(),0.f);
    dp.processSamples(a.data(),b.data(),a.size()); out.write((char*)b.data(),b.size()*4); if(n<a.size())break; }
}
