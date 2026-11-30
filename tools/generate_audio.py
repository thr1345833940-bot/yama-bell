"""Original deterministic modal synthesis; no third-party recordings."""
from pathlib import Path
import math, random, wave, struct
out=Path(__file__).resolve().parents[1]/'app/src/main/res/raw'; out.mkdir(exist_ok=True)
rate=24000
sounds={'brass':(570,[1,1.51,2.14,2.71,3.89],[1,.61,.42,.25,.11],1.1),'cow':(265,[1,1.34,1.91,2.48,3.23],[1,.72,.35,.2,.1],.65),'bright':(880,[1,1.47,2.24,3.13],[1,.5,.27,.12],1.4),'chime':(1110,[1,2.01,2.76,4.1],[1,.37,.2,.08],1.8)}
for name,(f,ratios,amps,decay) in sounds.items():
 rng=random.Random(41); vals=[]; phases=[rng.random()*6.28 for _ in ratios]
 for i in range(int(rate*min(3,decay*3))):
  t=i/rate; attack=min(1,t/.0015)
  val=sum(a*math.sin(2*math.pi*f*r*t+p)*math.exp(-t*(3+2*j)/decay) for j,(r,a,p) in enumerate(zip(ratios,amps,phases)))
  vals.append(attack*(val+(.09*rng.uniform(-1,1)*math.exp(-t*190))))
 peak=max(map(abs,vals)); samples=[int(v/peak*25000) for v in vals]
 with wave.open(str(out/(name+'.wav')),'wb') as w: w.setparams((1,2,rate,0,'NONE','not compressed')); w.writeframes(struct.pack('<'+'h'*len(samples),*samples))
vals=[]
for i in range(int(rate*.22)):
 t=i/rate; f=[523,659,784,1046][min(3,int(t/.045))]; phase=2*math.pi*f*t; vals.append(int(15000*math.tanh(4*math.sin(phase))*min(1,t/.002)*min(1,(.22-t)/.025)))
with wave.open(str(out/'retro.wav'),'wb') as w: w.setparams((1,2,rate,0,'NONE','not compressed')); w.writeframes(struct.pack('<'+'h'*len(vals),*vals))
