"""Strip metadata before inference and score the shipped JAR after inference."""
import csv,sys,subprocess,tempfile,hashlib
from pathlib import Path
from collections import defaultdict
base=Path(__file__).resolve().parent
mode,java,jar=sys.argv[1:]
assert mode in ('development','all')
dataset=base.parent.parent/'sample-data/external.csv'
assert hashlib.sha256(dataset.read_bytes()).hexdigest()=='f24ef6af8827bdd0b503db9f0e362683b132d9fb0705d0152ddb90750b0bab61'
cols='timestamp vehicle_id speed tilt_angle gyro_x gyro_y gyro_z'.split()
with tempfile.TemporaryDirectory() as tmp:
 path=Path(tmp)/'unlabelled.csv'
 with dataset.open() as src,path.open('w',newline='') as dst:
  w=csv.DictWriter(dst,fieldnames=cols,extrasaction='ignore')
  w.writeheader()
  n=0
  for row in csv.DictReader(src):
   if mode=='development' and row['vehicle_id']>'VH-004':break
   w.writerow(row);n+=1
 result=subprocess.run([java,'-jar',jar,'--replay-1hz',str(path)],check=True,text=True,capture_output=True)
events={int(r['row']):r['vehicle_id'] for r in csv.DictReader(result.stdout.splitlines())}
stats=defaultdict(lambda:[0,0,0,0,0])
records=[]
for ep in csv.DictReader((base.parent.parent/'sample-data/episodes.csv').open()):
 start,length=int(ep['start']),int(ep['length'])
 if start>=n:break
 matches=[i for i in range(start,start+length) if i in events]
 assert all(events[i]==ep['vehicle'] for i in matches)
 positive=int(ep['label'])
 part='development' if ep['vehicle']<='VH-004' else 'reserved'
 delay=matches[0]-start-int(length*.4) if matches and positive else None
 detected=bool(matches) and (delay is None or delay>=0)
 for key in (ep['event'],part,'total'):
  v=stats[key]; v[(0 if detected else 1) if positive else (2 if detected else 3)]+=1
  v[4]+=max(0,len(matches)-1)
 records.append([start,ep['vehicle'],part,ep['event'],positive,len(matches),delay])
assert sum(r[5] for r in records)==len(events)
for key,(tp,fn,fp,tn,dup) in stats.items():
 print(key,'TP FN FP TN repeats',tp,fn,fp,tn,dup,'sensitivity',round(100*tp/(tp+fn),3) if tp+fn else '-', 'FPR',round(100*fp/(fp+tn),3) if fp+tn else '-')
for key in ('development','reserved','total'):
 positives=[r for r in records if r[4] and (r[2]==key or key=='total')]
 if not positives:continue
 hits=sum(r[-1] is not None and 0<=r[-1]<=3 for r in positives)
 print(key,'within 3s',hits,'/',len(positives),f'{hits/len(positives):.2%}')
delays=sorted(r[-1] for r in records if r[-1]!=None)
if delays:print('Onset to alert seconds min/median/max',delays[0],delays[len(delays)//2],delays[-1], 'within 3s',sum(0<=d<=3 for d in delays))
if mode=='all':
 assert n==222002 and len(records)==2640
 (base/'recheck').mkdir(exist_ok=True)
 with (base/'recheck'/'original-predictions.csv').open('w',newline='') as f:
  w=csv.writer(f);w.writerow(['start','vehicle','partition','event','positive','alerts','delay_s']);w.writerows(records)
 assert hits>=.95*len(positives) and stats['total'][2:]==[0,1600,0] and min(delays)>=0
