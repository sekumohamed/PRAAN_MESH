from concurrent.futures import ProcessPoolExecutor
import csv, math
from fresh_check import evaluate, jar, digest, Path, data_files
from physics_trips import trips

seeds = range(83715921,83715929)
def batch(seed):
    return list(trips(seed))

def generate():
    with ProcessPoolExecutor(6) as pool:
        for group in pool.map(batch,seeds):
            yield from group

if __name__ == '__main__':
    build = digest(jar)
    assert build == '161D122251C7CDC1472CF529F05B56303147C83D9235232C9AAB194EE3826BE5'
    print(build, seeds, flush=True)
    counts = evaluate('physics',generate,'holdout8')
    assert digest(jar)==build
    path=Path('holdout8/physics')
    peaks={}
    with data_files('holdout8','physics')[0].open() as f:
        for row in csv.DictReader(f):
            k=row['vehicle_id']
            peaks[k]=max(peaks.get(k,0),math.hypot(*(float(row['gyro_'+i]) for i in 'xyz')))
    with (path/'scores.csv').open() as f:
        rows=list(csv.DictReader(f))
    assert len(rows)==len(peaks)==6400
    group=[r for r in rows if r['onset_s'] and peaks[r['id']]<12]
    delays=[float(r['delay_s']) for r in group if r['result']=='on_time']
    n=len(group); p=len(delays)/n; z=1.96
    center=p+z*z/(2*n)
    half=z*math.sqrt((p*(1-p)+z*z/(4*n))/n)
    print('Low rotation',len(delays),n,p,'max on time',max(delays),'Wilson 95%',[(center+x)/(1+z*z/n) for x in (-half,half)])
    for r in group:
        if r['result']!='on_time': print(r)
    assert p>=.95 and counts[4]==counts[6]==0
