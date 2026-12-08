"""Original SPUDZWARE vector voxel valley. No external images, game textures or generative assets."""
from pathlib import Path
import math
parts=['<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1600 900"><defs><linearGradient id="sky" x2="0" y2="1"><stop stop-color="#5e82a1"/><stop offset="1" stop-color="#c2ccd0"/></linearGradient><linearGradient id="shade" x2="0" y2="1"><stop stop-color="#151020" stop-opacity="0"/><stop offset="1" stop-color="#151020" stop-opacity=".35"/></linearGradient></defs><path fill="url(#sky)" d="M0 0h1600v900H0z"/>']
def path(points,color):parts.append('<path fill="'+color+'" d="M'+'L'.join(f'{x:.1f} {y:.1f}' for x,y in points)+'Z"/>')
def project(x,y,z):return 800+(x-z)*17,325+(x+z)*8-y*12
colors={'grass':('#547257','#334b45','#415c49'),'stone':('#7c8790','#505f70','#647080'),'soil':('#796c58','#4d5147','#59604f'),'leaf':('#587761','#334f49','#426555'),'wood':('#78644d','#514b42','#5d5648'),'water':('#668fa0','#456b85','#507c94')}
def box(x,y,z,width,height,depth,material):
 top,left,right=colors[material];v=[project(x,y,z),project(x+width,y,z),project(x+width,y,z+depth),project(x,y,z+depth)];u=[project(x,y+height,z),project(x+width,y+height,z),project(x+width,y+height,z+depth),project(x,y+height,z+depth)]
 path([v[3],v[2],u[2],u[3]],left);path([v[1],v[2],u[2],u[1]],right);path(u,top)
def height(x,z):
 hills=1.7+1.1*math.sin(x*.18)*math.cos(z*.14)
 ridge=9*math.exp(-((x+19)/9)**2-((z+17)/13)**2)+13*math.exp(-((x-13)/13)**2-((z+21)/8)**2)
 valley=2.5*math.exp(-((x-3)/9)**2-((z+1)/14)**2)
 return math.floor((hills+ridge-valley)*2)/2
# Intentionally composed far ridges and rectilinear cloud banks.
for x,y,w in [(85,110,210),(525,84,160),(1080,130,280),(1320,73,210)]:
 parts.append(f'<path fill="#e0e4e3" opacity=".65" d="M{x} {y}h{w}v18h-25v11H{x+15}v-11H{x}Z"/>')
for diagonal in range(-50,57):
 for x in range(-28,29,2):
  z=diagonal-x
  if z<-28 or z>28 or z%2:continue
  y=height(x,z);river=abs(x-(4+3*math.sin(z*.12)))<2.6 and -13<z<22
  if river:box(x,-1.8,z,2,.25,2,'water')
  else:box(x,min(-3,y-3),z,2,y-min(-3,y-3)+.35,2,'stone' if y>6 else 'grass')
  # Fixed forest patches leave the river and overlook in view.
  woodland=((x+17)**2+(z-1)**2<65 or (x-16)**2+(z-9)**2<80)
  if woodland and not river and (x*13+z*7)%5==0 and y<7:
   box(x+.65,y,z+.65,.55,3.5,.55,'wood');box(x-.35,y+2.4,z-.35,2.6,1.2,2.6,'leaf');box(x+.15,y+3.6,z+.15,1.6,1,1.6,'leaf')
parts.append('<path fill="url(#shade)" d="M0 0h1600v900H0z"/></svg>')
Path(__file__).resolve().parents[1].joinpath('src/assets/world.svg').write_text('\n'.join(parts))
