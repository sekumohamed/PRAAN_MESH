"""Independent contact labels from MuJoCo. Simplified rigid bodies, not a vehicle dynamics model."""
import sys
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parent/'physics_lib'))
import mujoco as mj
import numpy as np

def trips(seed=284375):
    rng=np.random.default_rng(seed)
    # Local ground, static wall and freely moving chassis. Low ground drag
    # approximates coasting. The wall is at x=0; controls run in a clear lane.
    model=mj.MjModel.from_xml_string('''<mujoco>
      <option timestep=".005" integrator="implicitfast"/>
      <worldbody>
        <geom name="road" type="plane" size="300 100 .1" friction=".012"/>
        <geom name="wall" type="box" pos=".25 0 .7" size=".25 4 .7" friction=".6"/>
        <body name="chassis">
          <freejoint/>
          <geom name="shell" type="box" size="2 .88 .65" mass="1400" friction=".012"/>
          <site name="imu"/>
        </body>
      </worldbody>
      <sensor><gyro site="imu"/></sensor>
    </mujoco>''')
    pair={model.geom('wall').id,model.geom('shell').id}
    d=mj.MjData(model)
    for kind in ('center','edge','coast','brake','uneven_brake'):
        for _ in range(160):
            mj.mj_resetData(model,d)
            speed=rng.uniform(9,22)
            approach=rng.uniform(5,8)
            side=rng.choice([-1,1])
            lane=side*(rng.uniform(0,2) if kind=='center' else rng.uniform(3.5,4.75) if kind=='edge' else 20)
            yaw=rng.uniform(-.15,.15)
            d.qpos[:]=[-2-speed*approach,lane,.65,np.cos(yaw/2),0,0,np.sin(yaw/2)]
            d.qvel[0]=speed
            decel=rng.uniform(2,8)
            rows=[];onset=None
            mj.mj_forward(model,d)
            for i in range(3001):
                if i%200==0:
                    # Instantaneous sampling with random incident phase.
                    v=np.linalg.norm(d.qvel[:2])*3.6
                    R=d.xmat[1].reshape(3,3)
                    tilt=np.degrees(np.arccos(np.clip(R[2,2],-1,1)))
                    rates=np.degrees(d.sensordata[:3])
                    rows.append(np.round([max(0,v+rng.normal(0,.25)),tilt+rng.normal(0,.2),*(rates+rng.normal(0,.45,3))],4))
                d.xfrc_applied[1,3]=0
                if kind in ('brake','uneven_brake') and d.time>=approach:
                    d.xfrc_applied[1,0]=-1400*min(decel,max(0,d.qvel[0]/.005))
                    if kind=='uneven_brake' and d.time<approach+2.5:
                        d.xfrc_applied[1,3]=15000*np.sin(17*d.time)
                mj.mj_step(model,d)
                if onset is None and abs(d.qpos[0])<4:
                    # Ground contact is not a collision. Use solver contacts
                    # rather than sensor values or requested trajectory class.
                    if any(set(c.geom)==pair for c in d.contact):
                        onset=round(i*.005,3)
                if d.warning.number.any():raise RuntimeError('MuJoCo warning')
            yield kind,onset,rows
