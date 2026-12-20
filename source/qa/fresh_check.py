"""Generate blinded 1 Hz streams, lock their labels, then run the frozen JAR."""
import csv, hashlib, os, subprocess, sys, runpy
from pathlib import Path
from datetime import datetime,timedelta
from collections import defaultdict
import numpy as np

root=Path(__file__).resolve().parent
os.chdir(root)
jar=root.parent.parent/'PRAAN-Mesh.jar'
def digest(p): return hashlib.sha256(Path(p).read_bytes()).hexdigest().upper()
baseline='C415A33C1BBC61CD3BA222EF33050888BCE6F764B22A79686EF4811112160055'
seed=81374621

def sibling():
    # New draws from the previously inspected external simulator.
    src=Path('external-generator.txt')
    assert digest(src)=='447CBE67DBB5C023A80796AE76D249EAD91DC7AA9DC1D4071154F11741572BE1'
    gen=runpy.run_path(str(src))
    np.random.seed(seed)
    for event,(a,b) in zip(gen['EVENT_CLASSES'],[(200,400),(40,70),(20,35),(40,70),(60,90),(60,90),(60,90)]):
        for _ in range(400):
            n=np.random.randint(a,b)
            data=gen['generate_event_sequence'](event,n)
            onset=int(.4*n) if data['accident'] else None
            rows=np.column_stack([data[k].round(2 if k in ('speed','tilt_angle') else 3) for k in ('speed','tilt_angle','gyro_x','gyro_y','gyro_z')])
            yield event,onset,rows

def data_files(folder,name):
    series={'physics':'mujoco','sibling':'vehicle'}[name]
    draw={'fresh':'a','newdraw':'b','holdout8':'holdout'}[folder]
    return tuple(root.parent.parent/'sample-data'/f'{series}-{draw}-{kind}.csv' for kind in ('sensors','labels'))

def evaluate(name,generate,folder='fresh'):
    directory=Path(folder)/name
    directory.mkdir(exist_ok=True,parents=True)
    inputs,labels=data_files(folder,name)
    with inputs.open('w',newline='') as f,labels.open('w',newline='') as l:
        w=csv.writer(f);y=csv.writer(l)
        w.writerow('timestamp vehicle_id speed tilt_angle gyro_x gyro_y gyro_z'.split())
        y.writerow(['id','group','onset_s','samples'])
        times=[(datetime(2026,1,1)+timedelta(seconds=t)).isoformat(' ') for t in range(401)]
        for i,(group,onset,rows) in enumerate(generate()):
            key=f'T{i:05}'
            y.writerow([key,group,onset,len(rows)])
            for t,r in enumerate(rows):w.writerow([times[t],key,*r])
    print(name,'labels',digest(labels),'inputs',digest(inputs),flush=True)
    return score(inputs,labels,directory,jar)

def score(inputs,labels,directory,jar):
    directory.mkdir(exist_ok=True,parents=True)
    out=directory/'alerts.csv'
    with out.open('w') as f:subprocess.run([sys.argv[1],'-jar',str(jar),'--replay-1hz',str(inputs)],stdout=f,check=True)
    alerts=defaultdict(list)
    for r in csv.DictReader(out.open()):alerts[r['vehicle_id']].append((datetime.fromisoformat(r['timestamp'])-datetime(2026,1,1)).total_seconds())
    stats=defaultdict(lambda:np.zeros(7,dtype=int))
    with (directory/'scores.csv').open('w',newline='') as f:
        w=csv.writer(f);w.writerow(['id','group','onset_s','first_alert_s','delay_s','result','extra'])
        for r in csv.DictReader(labels.open()):
            hits=alerts.pop(r['id'],[])
            t=hits[0] if hits else None
            delay=None
            if not r['onset_s']:status=4 if hits else 5
            elif not hits:status=3
            else:
                delay=round(t-float(r['onset_s']),6)
                status=2 if delay<0 else 0 if delay<=3 else 1
            extra=max(0,len(hits)-1)
            for k in (r['group'],'ALL'):
                stats[k][status]+=1;stats[k][6]+=extra
            w.writerow([r['id'],r['group'],r['onset_s'],t,delay,['on_time','late','early','miss','false_alarm','quiet'][status],extra])
    assert not alerts
    print('group on_time late early miss false_alarm quiet extra')
    for k,x in stats.items():print(k,*x)
    x=stats['ALL']
    print('Timed sensitivity %.3f%% | false alarms %.3f%%'%(100*x[0]/sum(x[:4]),100*x[4]/sum(x[4:6])))
    return x

if __name__=='__main__':
    if sys.argv[2]=='verify-draw':
        print('JAR',digest(jar))
        for name in ('sibling','physics'):
            x=score(*data_files('newdraw',name),Path('recheck')/('new-'+name),jar)
            assert x[0]>=.95*sum(x[:4]) and x[4]==0 and x[6]==0 and x[2]==0
        sys.exit(0)
    if sys.argv[2]=='newdraw':
        from physics_trips import trips
        seed=19463285
        print('JAR',digest(jar),flush=True)
        evaluate('sibling',sibling,'newdraw')
        evaluate('physics',lambda:trips(720491),'newdraw')
        sys.exit(0)
    if sys.argv[2]=='recheck':
        if len(sys.argv)>3:jar=Path(sys.argv[3]).resolve()
        print('JAR',digest(jar))
        passed=True
        for name,lh,sh in [
            ('sibling','8443132ECEE81B904BEE25B5E3D2DBF6C861B0DDEEFDF4D06B5D997F1A422FB1','9B076BA365C400299CA3570E3996E4392D1BD4EC8B473F61080C7365F9B4C739'),
            ('physics','D85CD17AE08C6ABC93B8956AA53DA65406F8E8E1CB6A4A4A16374ABA1E7EB623','F709DEA69199C073D7E1E0142E4A278211A028A55482A2F35FD60CFFF0C2BBF6')]:
            inputs,labels=data_files('fresh',name)
            assert digest(labels)==lh and digest(inputs)==sh
            print(name)
            x=score(inputs,labels,Path('recheck')/name,jar)
            passed &= x[0]>=.95*sum(x[:4]) and x[4]==0 and x[6]==0 and x[2]==0
        sys.exit(0 if passed else 1)
    assert digest(jar)==baseline,'Use recheck with updated builds to preserve the original results'
    if sys.argv[2]=='sibling': evaluate('sibling',sibling)
    else:
        from physics_trips import trips
        evaluate('physics',trips)
