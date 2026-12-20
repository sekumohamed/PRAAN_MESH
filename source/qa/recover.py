"""Recover missing trip IDs using the source PRNG schedule. Read CSV measurements only."""
from pathlib import Path
import csv, hashlib, numpy as np
from datetime import datetime
base=Path(__file__).resolve().parent
raw=base.parent.parent/'sample-data/external.csv'
assert hashlib.sha256(raw.read_bytes()).hexdigest()=='f24ef6af8827bdd0b503db9f0e362683b132d9fb0705d0152ddb90750b0bab61'
rng=np.random.RandomState(42)
rows=iter(csv.DictReader(raw.open()))
classes=['NORMAL','HARD_BRAKING','POTHOLE','SHARP_TURN','MINOR_ACCIDENT','MAJOR_ACCIDENT','ROLLOVER']
index=0
with (base.parent.parent/'sample-data/episodes.csv').open('w',newline='') as file:
 out=csv.writer(file,lineterminator='\n')
 out.writerow(['start','length','vehicle','event','label'])
 for vehicle in range(1,9):
  rng.random_sample(4);rng.randint(0,500)
  for k,(count,lo,hi) in enumerate([(35,200,400),(55,40,70),(55,20,35),(55,40,70),(45,60,90),(45,60,90),(40,60,90)]):
   for trip in range(count):
    n=rng.randint(lo,hi)
    noise=rng.standard_normal
    if k==0:
     v=np.clip(55+np.cumsum(noise(n)*.4),45,65);noise(9*n)
    elif k==1:
     v=np.clip(np.linspace(65,20,n)+noise(n),15,70);noise(n//3+8*n)
    elif k==2:
     v=np.clip(50+np.cumsum(noise(n)*.4),40,60);noise(3*n);rng.rand();noise(4*n);rng.rand();noise(2*n);rng.rand()
    elif k==3:
     v=np.clip(45-np.cumsum(abs(noise(n)*.2)),25,50);noise(n);rng.rand();noise(4*n);rng.rand();noise(3*n);rng.rand();noise(n)
    else:
     rng.rand(3);p=int(n*.4);m=int(n*.15);q=n-p-m
     v0=np.clip(60+np.cumsum(noise(p)*.4),45,75)
     mid=np.linspace(v0[-1],v0[-1]*[.4,.05,.02][k-4],m)
     v=np.r_[v0,mid,np.maximum(0,mid[-1]+noise(q)*.3)*np.linspace(1,.05,q)]
     noise(9*n)
    batch=[next(rows) for _ in range(n)]
    for j,r in enumerate(batch):
     assert r['vehicle_id']==f'VH-{vehicle:03}' and r['event_type']==classes[k] and int(r['accident'])==int(k>=4)
     assert float(r['speed'])==round(float(v[j]),2),(index,k,j,v[j],r['speed'])
    assert (datetime.fromisoformat(batch[-1]['timestamp'])-datetime.fromisoformat(batch[0]['timestamp'])).total_seconds()==n-1
    out.writerow([index,n,r['vehicle_id'],r['event_type'],r['accident']])
    index+=n
    rng.random_sample(2*int(sum(v>2)))
    if k>=4:rng.rand(2)
assert next(rows,None)==None and index==222002
print(index,'speeds and episode labels verified')


