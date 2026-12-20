# Draw the fixed road schematic with elevation contours and relief.
from PIL import Image,ImageDraw,ImageFilter
import numpy as np, math,random
from scipy.ndimage import gaussian_filter
random.seed(71)
S=2; W,H=900*S,506*S
y,x=np.mgrid[0:H,0:W]/S; x+=32;y+=100
def noise(w):
 z=gaussian_filter(np.random.default_rng(w).normal(size=(H,W)),w);return z/z.std()
z=40*np.cos((x-0.8*y)/123)+30*np.sin((x+y)/108)+17*np.sin((x+.5*y)/69)+6*np.sin((y-.14*x)/43)+6*noise(48)+1.5*noise(17)
dz=np.gradient(z)
light=np.clip((dz[0]+dz[1])*.36,-.5,.5)
r=np.random.default_rng(84).normal(0,1.6,x.shape)
f=np.clip(np.cos(z*.48)**64,0,1)
base=np.stack([16+9*light+r+4*f,40+22*light+r+13*f+z*.04,45+18*light+r+10*f+z*.03],axis=2)
im=Image.fromarray(np.uint8(np.clip(base,0,255)))
d=ImageDraw.Draw(im,'RGBA')
def loc(p):return (int((p[0]-32)*S),int((p[1]-100)*S))
def line(ps,c,w):d.line([loc(p) for p in ps],fill=c,width=int(w*S),joint='curve')
def poly(ps,c):d.polygon([loc(p) for p in ps],fill=c)
def dot(p,rad,c):
 x,y=loc(p);z=int(rad*S);d.ellipse((x-z,y-z,x+z,y+z),fill=c)
def xy(s,h=0):
 a=(300-25*math.pi)/2
 if s<a:return 125+s*4.6,237+h
 if s<=300-a:
  ang=(s-a)/25;return 125+a*4.6+(115-h)*math.sin(ang),352-(115-h)*math.cos(ang)
 return 125+(300-s)*4.6,467-h
def path(h=0,a=-30,b=330):
 return [xy(s,h) for s in np.linspace(a,b,int((b-a)*4)+2)]
for j in range(950):
 a=random.uniform(25,940);b=random.uniform(100,610)
 dist=min(abs(b-237),abs(b-467)) if a<634 else abs(math.hypot(a-634,b-352)-115)
 if dist<46 or (350<a<527 and 155<b<238) or (790<a<921 and 302<b<398):continue
 if math.sin(a/36+b/25)<-.3 and random.random()<.9:continue
 m=random.uniform(3,11)
 dot((a+3,b+4),m,'#0b1b2060')
 col=random.choice(['#173b37','#1c403d','#142f35','#1c3d39','#1a4541'])
 for i in range(6):
  an=i*math.pi/3;dot((a+.47*m*math.cos(an),b+.47*m*math.sin(an)),m*.57,col)
 poly([(a-m*.9,b),(a,b-m),(a-m*.12,b),(a+m*.55,b+m*.65)],'#7bada929')
 line([(a,b),(a+m*.6,b-m*.3)],'#08191b68',1)
for w,c in [(86,'#05121755'),(76,'#071a1e99'),(69,'#39504b'),(62,'#71847b'),(58,'#192b31'),(54,'#34424a')]:line(path(),c,w)
# lay-by
bay=[(308,218),(377,171),(468,171),(542,218)]
for k,c in [(4,'#71847b'),(0,'#28383e')]:
 pts=[(a,b+k-4) for a,b in bay];poly(pts+[(540,225),(310,225)],c)
line(path(-24,-30,41),'#b4c5c5',1.7);line(path(-24,90,330),'#b4c5c5',1.7)
line(path(24),'#b4c5c5',1.7)
for a in range(-28,330,5):line(path(0,a,a+2.65),'#e5dcb5',1.9)
for a in range(44,89,4):line(path(-24,a,a+1.8),'#97abaa',1)
for a,b in [(96,137),(146,209)]:
 line(path(-33,a,b),'#9ba39a',2)
 for s in np.arange(a,b,3):dot(xy(s,-33),1.7,'#eac380')
for s in [100,200]:
 line([xy(s,-37),xy(s,37)],'#7fd7ca99',1)
for s in [0,300]:
 for h in [-.9,.9]:line([xy(s+h,-29),xy(s+h,29)],'#65ddd282',2)
 for h in [-32,32]:dot(xy(s,h),4,'#7bdac7');dot(xy(s,h),2,'#10343d')
for s in [109,117,125,157,165,173,181,189]:
 poly([xy(s-1,34),xy(s,40),xy(s+1,34),xy(s,46)],'#ecbe62')
im.save('drive/assets/terrain.png')
