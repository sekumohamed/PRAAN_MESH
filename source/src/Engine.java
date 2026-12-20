import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.CRC32;
import static java.lang.Math.*;

/** Each node has a dedicated loopback UDP port. Logical time is in 20 ms steps.
 * Only decoded messages cross into the receiving node. Ground truth drives sensors and channel faults. */
class Engine implements AutoCloseable {
 static final int DT=20;
 static final int PASS=10;
 enum Phase { FOLLOW, OUT, ALONGSIDE, RETURN, AHEAD, ABORT, BEHIND }
 Phase phase;
 int phaseStart;
 static final int DEFAULT_SPEED=504; // Tenths of a km/h, exactly 14 m/s.
 static final double ARC=(300-PI*25)/2;
 static final String[] NODES={"V17","V42","H07","DESK"};
 static final String[] TITLE={"Guardrail impact","Viewpoint stop","Parallel vehicles","Radio shadow","Vehicle rollover","Emergency braking","Two impacts","Silent departure","Packet corruption","Normal passage","Same-lane overtake"};
 static final String[] GOAL={"Impact, speed loss and a stationary vehicle","A planned stop with a smooth restart","Track both vehicles and their exit tags","A blocked uplink followed by recovery","A low-speed tip beyond the road edge","Hard braking followed by a restart","Separate impacts just 1.5 seconds apart","A vehicle leaves coverage without an impact","Damaged payload and a lost acknowledgement","A routine journey through both gates","Follow through the bend, then pass on the exit straight"};
 static final int[] END={19800,36400,25600,23800,21000,32400,22000,20800,21200,25100,33000};
 static String fmt(String f,Object... a){return String.format(Locale.ROOT,f,a);}
 static String time(int ms){return fmt("%02d:%02d.%02d",ms/60000,ms/1000%60,ms/10%100);}
 static double clip(double n){return max(0,min(1,n));}
 static double ease(double u){u=clip(u);return u*u*(3-2*u);}
 static double[] pose(double s){
    if(s<ARC)return new double[]{s,0,0};
    if(s<=300-ARC){double a=(s-ARC)/25;return new double[]{ARC+25*sin(a),25-25*cos(a),a};}
    return new double[]{300-s,50,PI};
 }
 static String sector(double s){return s<100?"Z1":s<200?"Z2":"Z3";}
 static class Car {
   int id,seq,stable,tilted,hit=-1,atGate=-1,target=DEFAULT_SPEED; boolean sent,ended;
   double s,v=14,cruise=14,offset,roll,g,peak,drop,fix,peakFix;
   double[] speedHist=new double[16],speed=new double[180],acc=new double[180];
   int cursor; int rssi=-99; String reason="";
   Car(int id){this.id=id; Arrays.fill(speedHist,14);s=0;}
   void step(int scene,int t,double followingLimit){
     // Prescribed driving manoeuvres. The IMU sees the resulting speed change and roll.
     double u=t/1000.0,old=v; double impact=10+(id==1?1.5:0);
     // Slew the cruise setting before applying the scripted manoeuvre.
     // A slider change must never look like an instantaneous impact to the IMU.
     double limit=2.5*DT/1000.0;
     cruise+=max(-limit,min(limit,target/36.0-cruise));
     v=scene==PASS?min(old+limit,min(cruise,followingLimit)):cruise;
     if(scene==1||scene==5){
        double stop=scene==1?3.5:1.8,begin=scene==1?3:5,rest=scene==1?7:3;
        v=cruise*(1-clip((u-begin)/stop)+clip((u-begin-stop-rest)/3));
        if(scene==1)offset=9.6*(ease((u-3)/2.7)-ease((u-13.5)/2.1));
     }else if(scene==4){
        v=cruise*(1-.5*clip((u-7)/2)-.5*clip((u-12)/1.5));
        roll=101*ease((u-11.2)/1.5);offset=13*ease((u-10.4)/3);
     }else if(scene==7){
        offset=19*ease((u-9)/4);v=cruise*(1-clip((u-10)/3));
     }else if(scene==0||scene==3||scene==6||scene==8){
        v=cruise*(1-clip((u-impact)/.20));offset=4.2*ease((u-impact+1.3)/1.45);
     }
     if(scene==2)offset=id==0?0:-5;
     if(scene==6&&id==1)offset=-5-.9*ease((u-10)/1.5);
     s+=(v+old)*DT/2000.0;
     if(t%200==0)fix=s+.6*sin(.7*u+id);
     g=abs((v-old)/.02/9.81)+.014*abs(sin(t*.002+id)*cos(t*.009));
     speed[cursor%180]=v*3.6;acc[cursor%180]=g;cursor++;
     double dv=speedHist[cursor%16]-v;speedHist[cursor%16]=v;
     // Detection has no scenario labels. Latch a shock, then require sustained stillness.
     if(g>peak)peak=g;
     if(g>=3.5&&dv>=8&&hit<0){hit=t;drop=dv;peakFix=fix;}
     if(hit>=0&&t-hit>3000&&!sent)hit=-1;
     stable=v<.8?stable+DT:0;tilted=abs(roll)>=65?tilted+DT:0;
     if(!sent){
       if(hit>=0&&stable>=1000)reason="IMPACT";
       else if(tilted>=1000&&stable>=700)reason="ROLL";
     }
   }
 }
 record Frame(String type,int src,int dst,int car,int seq,int stamp,int pos,int speed,int peak,int roll,int dv,int corroborated){
   String key(){return car+"-"+seq;}
   String ident(){return NODES[car]+"-"+fmt("%03d",seq);}
   boolean departure(){return type.equals("DEPART");}
   boolean event(){return type.equals("IMPACT")||type.equals("ROLL")||departure();}
   byte[] pack(){
     String body=String.join("|","PM1",type,""+src,""+dst,""+car,""+seq,""+stamp,""+pos,""+speed,""+peak,""+roll,""+dv,""+corroborated);
     CRC32 crc=new CRC32();crc.update(body.getBytes(StandardCharsets.US_ASCII));
     return (body+fmt("|%08X",crc.getValue())).getBytes(StandardCharsets.US_ASCII);
   }
   static Frame parse(byte[] bytes){
     String p=new String(bytes,StandardCharsets.US_ASCII); int ix=p.lastIndexOf('|');
     if(ix<1||ix!=bytes.length-9) return null;
     CRC32 crc=new CRC32();crc.update(bytes,0,ix);
     if(!p.substring(ix+1).equals(fmt("%08X",crc.getValue())))return null;
     try{
       String[] fields=p.substring(0,ix).split("[|]",-1);
       if(fields.length!=13||!fields[0].equals("PM1")||!Set.of("BEACON","IMPACT","ROLL","DEPART","ACK","GAP","CLEAR").contains(fields[1]))return null;
       int[] a=new int[11];for(int i=0;i<11;i++)a[i]=Integer.parseInt(fields[i+2]);
       if(a[0]<0||a[0]>3||a[1]<0||a[1]>3||a[2]<0||a[2]>1||a[3]<1||a[4]<0)return null;
       if(fields[1].equals("DEPART")&&(a[0]!=2||a[1]!=3||a[10]!=1))return null;
       return new Frame(fields[1],a[0],a[1],a[2],a[3],a[4],a[5],a[6],a[7],a[8],a[9],a[10]);
     }catch(RuntimeException ex){return null;}
   }
   Frame reply(){return new Frame("ACK",dst,src,car,seq,stamp,0,0,0,0,0,0);}
   Frame relay(int corr){return new Frame(type,2,3,car,seq,stamp,pos,speed,peak,roll,dv,corr);}
 }
 record Log(int ms,String label,String detail,String raw){}
 record Air(int due,int begin,Frame f,int db,int tryNo,boolean drop,boolean damage){}
 static class Pending {Frame f;int tries,next;Pending(Frame f){this.f=f;}}
 final DatagramSocket[] port=new DatagramSocket[4];
 final InetAddress host=InetAddress.getByName("127.0.0.1");
 final List<Air> air=new ArrayList<>(); final List<Log> logs=new ArrayList<>();
 final Map<String,Pending> queue=new LinkedHashMap<>();
 final Map<String,Frame> cases=new LinkedHashMap<>();
 record Report(Frame event,int received){
   String zone(){return sector(event.pos/10.0);}
   int delay(){return received-event.stamp;}
   String summary(){
     if(event.departure())return fmt("SIMULATED REVIEW | H07 %s | %s possible departure | estimated stop %.1f m from A | roadside track and missing beacons | tracked speed %.2f m/s | vehicle sensors unavailable | sent %d ms | received %d ms | delay %d ms",
        zone(),event.ident(),event.pos/10.,event.speed/100.,event.stamp,received,delay());
     return fmt("SIMULATED REVIEW | H07 %s | %s %s | %.1f m from A | peak %.2f g | roll %d deg | speed loss %.2f m/s | speed %.2f m/s | post cue %s | sent %d ms | received %d ms | delay %d ms",
       zone(),event.ident(),event.type,event.pos/10.,event.peak/100.,event.roll,event.dv/100.,event.speed/100.,
       event.corroborated!=0?"yes":"no",event.stamp,received,delay());
   }
 }
 final List<Report> reports=new ArrayList<>();
 // Simulated H07 observations, separate from the radio and vehicle IMU.
 // Assume a track is associated with a previously received vehicle beacon.
 record Track(double along,double lateral,double speed){}
 Track observe(Car c){
    if(c.s<100||c.s>220)return null;
    return new Track(round(c.s*10)/10.,round(c.offset*10)/10.,round(c.v*10)/10.);
 }
 static class DepartureTracker {
   Track previous,first;
   int streak;
   boolean alerted;
   boolean update(Track sample,boolean missing){
     if(alerted)return false;
     if(sample==null||!missing||sample.lateral<12||previous==null||
         sample.lateral<=previous.lateral||sample.speed>=previous.speed){
       streak=0;
     }else{
       if(streak++==0)first=previous;
     }
     previous=sample;
     if(streak<4||first.speed-sample.speed<1)return false;
     alerted=true;
     return true;
   }
   double stopEstimate(){
     double slowing=(first.speed-previous.speed)/(streak*.1);
     return min(300,previous.along+min(10,previous.speed*previous.speed/(2*slowing)));
   }
 }
 DepartureTracker[] trackers;
 void roadside(Car car){
    int i=car.id;
    var tracker=trackers[i];
    boolean silent=last[i]>=0&&ms-last[i]>=1500&&seen[i].type.equals("BEACON")&&seen[i].speed>=500;
    Track track=observe(car);
    if(!tracker.update(track,silent))return;
    log("TRACK",NODES[i]+"   off-road track",fmt("H07 | offset %.1f m | silence %d ms",track.lateral,ms-last[i]));
    // Missing vehicle IMU fields are explicitly unavailable.
    reliable(new Frame("DEPART",2,3,i,900+i,ms,(int)round(tracker.stopEstimate()*10),
      (int)round(track.speed*100),-1,-1,-1,1));
 }
 final Set<String> incoming=new HashSet<>(); final Set<Integer> gaps=new HashSet<>(),deskGaps=new HashSet<>();
 final Frame[] seen=new Frame[2]; final int[] last={-1,-1};
 int scene,ms,tx,rx,forwarded,ack,drops,bad,retries,duplicates,gateIn,gateOut,tags,deskTime,latency,firstTx=-1,postTime=-1,lastPulse=-10000,lastAck=-10000;
 int rssi=-99;boolean lostAck,corrupt;String info=""; Car[] cars;
 Engine(int id)throws IOException {
    try{for(int i=0;i<4;i++){port[i]=new DatagramSocket(0,host);port[i].setSoTimeout(25);}}catch(IOException e){close();throw e;}
    reset(id);
 }
 public void close(){for(var p:port)if(p!=null)p.close();}
 boolean missV42Tag;
 void reset(int id){reset(id,false);}
 void reset(int id,boolean simulateMiss){
    missV42Tag=id==2&&simulateMiss;
    reports.clear();
    trackers=new DepartureTracker[]{new DepartureTracker(),new DepartureTracker()};
    duration=END[id];
    phase=Phase.FOLLOW;phaseStart=0;
    scene=id;ms=tx=rx=forwarded=ack=drops=bad=retries=duplicates=gateIn=gateOut=tags=deskTime=latency=0;
    lostAck=corrupt=false;lastAck=lastPulse=-10000;firstTx=postTime=-1;info="";rssi=-99;
    Arrays.fill(seen,null);Arrays.fill(last,-1);cases.clear();incoming.clear();gaps.clear();deskGaps.clear();air.clear();queue.clear();logs.clear();
    cars=(id==PASS||id==2||id==6)?new Car[]{new Car(0),new Car(1)}:new Car[]{new Car(0)};
    log("START",TITLE[id],"");
    if(id==PASS){
      place(cars[0],20);place(cars[1],0);
      setCruise(cars[0],360);setCruise(cars[1],600);
      prepareFollow();
    }
    for(int i=0;i<4;i++)log("BIND",NODES[i]+"   127.0.0.1:"+port[i].getLocalPort(),"");
 }
 // Stay on the approach before each scripted manoeuvre.
 int startLimit(){return scene==PASS?30:scene==2||scene==9?100:scene==1?10:20;}
 int startLow(int id){return scene==PASS&&id==0?20:0;}
 int startHigh(int id){return scene==PASS&&id==1?10:startLimit();}
 void place(Car car,int metres){
    if(car.cursor!=0||metres<startLow(car.id)||metres>startHigh(car.id))throw new IllegalArgumentException("Invalid start");
    car.s=car.fix=metres;
    if(car.id==1&&scene!=PASS)car.offset=-5;
 }
 int duration;
 int minSpeed(){return scene==PASS||scene==2||scene==9?360:420;}
 int maxSpeed(){return scene==PASS||scene==2||scene==9?600:540;}
 void setCruise(Car car,int speed){
    if(car.cursor!=0||speed<minSpeed()||speed>maxSpeed())throw new IllegalArgumentException("Invalid cruise speed");
    car.target=speed;
    car.v=car.cruise=speed/36.0;
    Arrays.fill(car.speedHist,car.v);
    if(speed!=DEFAULT_SPEED&&scene!=PASS)log("SPEED",NODES[car.id]+fmt("   %.1f km/h",speed/10.0),"");
    // Preserve the finish buffer for the slowest vehicle on through drives.
    if(scene==1||scene==2||scene==5||scene==9){
       double extra=(300-car.s)/car.cruise-300.0/14;
       duration=max(duration,END[scene]+DT*(int)ceil(extra*1000/DT));
    }
 }
 boolean adjustable(Car car){
    if(ms>=duration||car.ended||car.sent||car.hit>=0)return false;
    return switch(scene){
      case 0,3,6,8 -> ms<10000+1500*car.id;
      case 4 -> ms<12000;
      case 7 -> ms<10000;
      default -> true;
    };
 }
 void liveSpeed(Car car,int speed){
    if(!adjustable(car)||car.target==speed||speed<minSpeed()||speed>maxSpeed())return;
    car.target=speed;
    log("SPEED",NODES[car.id]+fmt("   target %.1f km/h",speed/10.0),"");
    // Bound travel time even when slowing down partway through a through drive.
    if(scene==1||scene==2||scene==5||scene==9){
       double remaining=(300-car.s)/min(car.cruise,speed/36.0);
       double lost= switch(scene){
         case 1 -> max(0,min(10.25,16.5-ms/1000.0));
         case 5 -> max(0,min(5.4,12.8-ms/1000.0));
         default -> 0;
       };
       duration=max(duration,ms+DT*(int)ceil((remaining+lost+2)*1000/DT));
    }
 }
 int end(){return duration;}
 void log(String l,String d,String raw){logs.add(new Log(ms,l,d,raw));}
 static String route(Frame f){return NODES[f.src]+" > "+NODES[f.dst];}
 static String key(Frame f){return f.src+"-"+f.dst+"-"+f.key();}
 int signal(Car c){
   double[] xy=pose(c.s);double distance=hypot(xy[0]-157,xy[1]-25);
   double p=-41-22*log10(max(1,distance))+2*sin(ms*.003+c.id);
   if(scene==3&&ms>=9200&&ms<16000)p-=58;
   if(scene==7&&ms>=9700)p-=64;
   return (int)round(p);
 }
 void send(Frame f,int attempt){
    int db=f.src<2?signal(cars[f.src]):f.dst<2?signal(cars[f.dst]):-53;
    boolean drop=db< -102,damage=false;
    if(scene==8&&f.event()&&f.src<2&&!corrupt){damage=corrupt=true;}
    if(scene==8&&f.type.equals("ACK")&&f.dst<2&&!lostAck){drop=lostAck=true;}
    if(f.src<2){tx++;if(f.event()&&firstTx<0)firstTx=ms;}
    if(f.src==2&&f.dst==3)forwarded++;
    int delay=f.type.equals("ACK")?140:f.dst==3?240:200+20*(f.car%2);
    air.add(new Air(ms+delay,ms,f,db,attempt,drop,damage));
    log(attempt>1?"RETRY":"TX",route(f)+"   "+f.type+"   #"+f.seq,new String(f.pack(),StandardCharsets.US_ASCII));
 }
 void reliable(Frame f){
    var p=new Pending(f);queue.put(key(f),p);attempt(p);
 }
 void attempt(Pending p){p.tries++;if(p.tries>1)retries++;send(p.f,p.tries);p.next=ms+min(2400,800*p.tries);}
 void transit(Air a)throws IOException {
   Frame e=a.f;byte[] b=e.pack();
   if(a.drop){drops++;log("LOSS",route(e)+(a.db< -102?"   below sensitivity":"   ACK lost"),"");return;}
   if(a.damage)b[5]^=1;
   // Successful on-air frames travel through actual OS sockets, even in the verification runs.
   port[e.src].send(new DatagramPacket(b,b.length,host,port[e.dst].getLocalPort()));
   DatagramPacket msg=new DatagramPacket(new byte[512],512);
   try{port[e.dst].receive(msg);}catch(SocketTimeoutException ex){drops++;log("LOSS","UDP receive timeout","");return;}
   byte[] data=Arrays.copyOf(msg.getData(),msg.getLength());
   Frame f=Frame.parse(data);String raw=new String(data,StandardCharsets.US_ASCII);
   if(f==null||!msg.getAddress().equals(host)||msg.getPort()!=port[f.src].getLocalPort()||f.dst!=e.dst||f.src!=e.src){
      bad++;log("REJECT","Frame failed validation",raw);return;
   }
   if(f.type.equals("ACK")){
      String k=f.dst+"-"+f.src+"-"+f.key();
      var p=queue.get(k);if(p!=null&&p.f.stamp==f.stamp){queue.remove(k);ack++;lastAck=ms;log("ACK",route(f)+"   "+f.ident(),raw);}return;
   }
   log("RX",route(f)+"   "+f.type+"   #"+f.seq,raw);
   if(f.dst==2){
      rx++;rssi=a.db;last[f.car]=ms;seen[f.car]=f;
      if(gaps.remove(f.car))reliable(new Frame("CLEAR",2,3,f.car,20000+ms,ms,f.pos,0,0,0,0,0));
      if(f.event()){
        send(f.reply(),1);
        if(!incoming.add(f.key())){duplicates++;log("DUP","Already forwarded   "+f.ident(),"");return;}
        postTime=ms;reliable(f.relay(abs(f.stamp-lastPulse)<2000?1:0));
      }
   }else if(f.dst==3){
      send(f.reply(),1);
      if(f.type.equals("GAP")){deskGaps.add(f.car);log("CHECK","Telemetry missing   "+NODES[f.car],"");}
      else if(f.type.equals("CLEAR")){deskGaps.remove(f.car);log("CLEAR","Telemetry resumed","");}
      else if(f.event()&&cases.putIfAbsent(f.key(),f)==null){
         Report report=new Report(f,ms);reports.add(report);
         deskTime=ms;latency=report.delay();log("CASE",f.ident()+"   "+report.zone()+"   "+latency+" ms",report.summary());
      }else duplicates++;
   }
 }
 Frame sample(Car c,String kind){return new Frame(kind,c.id,2,c.id,++c.seq,ms,(int)round(c.fix*10),(int)round(c.v*100),(int)round(c.peak*100),(int)round(c.roll),(int)round(c.drop*100),0);}
 void transition(Phase next,String detail){
    phase=next;phaseStart=ms;log("PASS",detail,"");
 }
 // Closed course with an empty second lane. All distances are simulated.
 void passingStep(){
    Car lead=cars[0],rear=cars[1];
    double gap=lead.s-rear.s;
    double progress=clip((ms-phaseStart)/1300.0);
    switch(phase){
      case FOLLOW -> {
        if(rear.s>=300-ARC&&rear.s<205&&gap<=14&&rear.cruise-lead.cruise>=5)
          transition(Phase.OUT,"V42 moving out");
      }
      case OUT -> {
        rear.offset=-5*ease(progress);
        if(progress>=1){
          if(rear.target<=lead.target&&gap>=9.9)transition(Phase.ABORT,"V42 returning behind");
          else transition(Phase.ALONGSIDE,"V42 in passing lane");
        }
      }
      case ALONGSIDE -> {
        if(gap<=-12&&rear.s<276&&rear.v>=lead.v)
          transition(Phase.RETURN,"V42 returning ahead");
        else if(gap>=10&&rear.s<276&&rear.cruise<=lead.cruise)
          transition(Phase.ABORT,"V42 returning behind");
      }
      case ABORT -> {
        rear.offset=-5*(1-ease(progress));
        if(progress>=1)transition(Phase.BEHIND,"V42 pass cancelled");
      }
      case RETURN -> {
        rear.offset=-5*(1-ease(progress));
        if(progress>=1)transition(Phase.AHEAD,"V42 pass complete");
      }
      case AHEAD,BEHIND -> {}
    }
 }
 void prepareFollow(){
    if(scene!=PASS)return;
    Car rear=cars[1];
    rear.v=min(rear.cruise,followingLimit(rear));
    Arrays.fill(rear.speedHist,rear.v);
 }
 double followingLimit(Car car){
    if(scene!=PASS||phase==Phase.ALONGSIDE)return Double.POSITIVE_INFINITY;
    int front=phase==Phase.RETURN||phase==Phase.AHEAD?1:0;
    Car leader=cars[front];
    if(car.id==front||leader.ended)return Double.POSITIVE_INFINITY;
    // Ease down to the leader's speed as the gap closes.
    return max(0,leader.v+.55*(leader.s-car.s-10));
 }
 void step()throws IOException {
    if(ms>=end())return;ms+=DT;
    if(scene==PASS)passingStep();
    double firstLimit=followingLimit(cars[0]);
    double secondLimit=cars.length==2?followingLimit(cars[1]):Double.POSITIVE_INFINITY;
    for(Car c:cars){
      c.step(scene,ms,c.id==0?firstLimit:secondLimit);
      if(scene==PASS&&ms==DT)log("SPEED",NODES[c.id]+fmt("   target %.1f km/h",c.target/10.0),"");
      if(ms==DT){
         gateIn++;
         if(c.fix>0)log("START",NODES[c.id]+"   "+(int)c.fix+" m past gate A","");
         else log("GATE A",NODES[c.id]+"   entered","");
      }
      if(!c.ended&&c.s>=300){
         c.ended=true;gateOut++;
         if(missV42Tag&&c.id==1){info="V42 exited  /  Simulated missed tag";log("GATE B","V42 exited, simulated missed tag","");}
         else{tags++;log("GATE B",NODES[c.id]+"   exited, tag read","");}
      }
      // Post vibration and acoustic peaks are simulated from the local impulse and proximity.
      double coupling=max(0,1-abs(c.s-150)/30),motion=c.g*.11*coupling,audio=c.g*1.4*coupling;
      if(motion>=.35&&audio>=2.5&&ms-lastPulse>300){lastPulse=ms;log("POST","Shock + sound near H07",fmt("%.2f g / %.2f %%",motion,audio));}
      if(!c.sent&&!c.reason.isEmpty()){c.sent=true;reliable(sample(c,c.reason));}
      else if(!c.ended&&!c.sent&&ms%1000==DT+c.id*100)send(sample(c,"BEACON"),1);
    }
    var due=new ArrayList<Air>();for(var a:air)if(a.due<=ms)due.add(a);air.removeAll(due);
    for(Air a:due)transit(a);
    if(ms%100==0)for(Car car:cars)roadside(car);
    for(var p:new ArrayList<>(queue.values()))if(ms>=p.next){
       if(p.tries>=7){log("FAILED","No receipt after 7 attempts",p.f.ident());queue.remove(key(p.f));}
       else attempt(p);
    }
    for(int i=0;i<cars.length;i++)if(!cars[i].ended&&last[i]>=0&&ms-last[i]>=3500&&!seen[i].event()&&gateOut<gateIn&&gaps.add(i)){
       Frame o=seen[i];reliable(new Frame("GAP",2,3,i,10000+ms,ms,o.pos,0,0,0,0,0));
    }
 }
 void until(int target)throws IOException{while(ms+DT<=min(target,end()))step();}
 Frame recent(){Frame ret=null;for(var f:cases.values())ret=f;return ret;}
 String csv(){
   StringBuilder b=new StringBuilder("time_ms,stage,detail,frame\n");
   for(var l:logs)b.append(l.ms).append(",").append(l.label).append(",\"").append(l.detail.replace("\"","\"\"")).append("\",\"").append(l.raw).append("\"\n");
   return b.toString();
 }
}
