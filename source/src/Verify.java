import java.io.*;
import java.nio.file.*;
import java.util.*;
class Verify {
 // Script labels and event onsets in simulated milliseconds. Zero means
 // no incident. Drive 8 starts moving off the route at 9 seconds.
 static final int[][] onset={{10000},{0},{0,0},{10000},{11200},{0},{10000,11500},{9000},{10000},{0},{0,0}};
 static void departureControls()throws Exception{
   // Remove the new observation while retaining the full departure and outage.
   try(var e=new Engine(7){@Override Track observe(Car c){return null;}}){
     e.until(e.end());
     check(e.reports.isEmpty()&&e.deskGaps.contains(0),"missing tracker must give coverage only");
   }
   // Force radio loss during benign driving, including braking and a viewpoint stop.
   try(var e=new Engine(1){@Override int signal(Car c){return ms>2400?-125:super.signal(c);}}){
     for(int id:new int[]{1,2,5,9,10}){
       e.reset(id);e.until(e.end());
       check(e.drops>0&&e.deskGaps.size()==e.cars.length&&e.cases.isEmpty(),"ordinary outage "+id);
     }
   }
   // Same departing track with healthy beacons cannot trip this two-signal rule.
   try(var e=new Engine(7){@Override int signal(Car c){return -70;}}){
     e.until(e.end());check(e.reports.isEmpty()&&e.deskGaps.isEmpty(),"track alone");
   }
   for(int mode=0;mode<3;mode++){
     var t=new Engine.DepartureTracker();
     for(int i=0;i<10;i++){
       double offset=mode==0?13:mode==1?11+i*.5:i<4?12+i:0;
       check(!t.update(new Engine.Track(140,offset,mode==1?12:14-i*.5),true),"static, steady or transient track");
     }
   }
   System.out.println("PASS - tracker disabled, five benign outages, healthy beacons, stationary, steady and short-lived tracks");
 }
 static void acceptance()throws Exception{
   int positives=0,negative=0,detected=0,falseAlarms=0,departures=0,complete=0;
   int worstDetection=0,worstNormal=0,normalAlerts=0,sent=0,received=0,duplicateTests=0;
   int outage=0,corruption=0;
   final int repeats=11;
   var random=new Random(707);
   try(Engine e=new Engine(0)){
     check(e.host.isLoopbackAddress(),"loopback only");
     for(int run=0;run<repeats;run++)for(int id=0;id<onset.length;id++){
       e.reset(id);
       if(run>0){
         for(var car:e.cars){
           int lo=e.startLow(car.id),hi=e.startHigh(car.id);
           e.place(car,run==1?lo:lo+random.nextInt(hi-lo+1));
           e.setCruise(car,run==1?500:e.minSpeed()+random.nextInt(e.maxSpeed()-e.minSpeed()+1));
         }
         e.prepareFollow();
       }
       boolean normal=id!=3&&id!=7&&id!=8;
       e.until(e.end());
       String label="drive "+(id+1)+" run "+run;
       check(e.ms==e.end()&&e.gateIn==onset[id].length&&e.queue.isEmpty()&&e.air.isEmpty(),label+" workflow");
       check(e.logs.stream().noneMatch(l->l.label().equals("FAILED")),label+" retry exhaustion");
       int[] first=new int[e.cars.length],cases=new int[e.cars.length];
       var packets=new HashMap<String,Integer>();
       for(var l:e.logs){
         if(l.label().equals("TX")||l.label().equals("RETRY")){
           var f=Engine.Frame.parse(l.raw().getBytes(java.nio.charset.StandardCharsets.US_ASCII));
           check(f!=null,label+" malformed outgoing frame");
           if(f.event()&&(f.src()<2||f.departure())&&first[f.car()]==0)first[f.car()]=l.ms();
           if(normal){sent++;packets.merge(l.raw(),1,Integer::sum);}
         }else if(normal&&(l.label().equals("RX")||l.label().equals("ACK"))){
           check(packets.getOrDefault(l.raw(),0)>0,label+" unexpected delivery");
           packets.merge(l.raw(),-1,Integer::sum);received++;
         }
       }
       for(var report:e.reports){
         var f=report.event();int car=f.car();
         cases[car]++;
         check(f.src()==2&&f.dst()==3&&f.stamp()==first[car],label+" report route");
         check(report.summary().contains("H07")&&e.csv().contains(report.summary()),label+" missing report");
         double truth=e.cars[car].s;
         check(Math.abs(truth-f.pos()/10.)<2&&report.zone().equals(truth<100?"Z1":truth<200?"Z2":"Z3"),label+" search zone");
         if(id==7){
           check(f.departure()&&e.trackers[car].alerted&&e.deskGaps.contains(car)&&!e.cars[car].sent,label+" roadside evidence");
           departures++;
         }else check(id==4?f.type().equals("ROLL")&&f.roll()>=65:f.type().equals("IMPACT")&&f.peak()>=350&&f.dv()>=800,label+" evidence");
         check(report.delay()>0,label+" delivery order");
         if(normal){normalAlerts++;worstNormal=Math.max(worstNormal,report.delay());}
         if(id==3)outage=Math.max(outage,report.delay());
         if(id==8)corruption=Math.max(corruption,report.delay());
       }
       for(int car=0;car<first.length;car++){
         int start=onset[id][car];
         if(start>0){
           positives++;
           if(first[car]>0){detected++;check(first[car]>=start,label+" premature");worstDetection=Math.max(worstDetection,first[car]-start);}
           check(cases[car]==1,label+" missing or duplicate case");
         }else{
           negative++;if(first[car]!=0)falseAlarms++;
           check(cases[car]==0,label+" unexpected case");
         }
       }
       if(id==3)check(e.retries>0&&e.drops>0&&e.deskGaps.isEmpty(),label+" recovery");
       if(id==8){check(e.bad==1&&e.duplicates==1&&e.reports.size()==1,label+" duplicate at post");duplicateTests++;}
       if(!e.reports.isEmpty())check(e.ack>=2*e.reports.size(),label+" acknowledgements");
       complete++;
       // Re-deliver each validated relay after completion to isolate desk deduplication.
       for(var report:List.copyOf(e.reports)){
         int n=e.reports.size(),previous=e.duplicates;
         e.transit(new Engine.Air(e.ms,e.ms,report.event(),-53,2,false,false));
         check(e.reports.size()==n&&e.duplicates==previous+1,label+" duplicate at desk");
         duplicateTests++;
       }
     }
   }
   System.out.println("\nSCRIPTED ACCEPTANCE | 11 scripts x 11 runs | default, 50 km/h and 9 seeded variations");
   System.out.println("All incident detections "+detected+"/"+positives+" | false alerts "+falseAlarms+"/"+negative+" | worst onset to alert "+worstDetection+" ms");
   System.out.println("Silent departures included "+departures+"/"+repeats+" | impact/roll "+(detected-departures)+"/"+(positives-repeats));
   check(departures==repeats&&falseAlarms==0,"departure and false alarm regression");
   System.out.println("Normal packets "+received+"/"+sent+" | normal alerts "+normalAlerts+" | worst alert to desk "+worstNormal+" ms");
   System.out.println("Fault runs, maximum desk delay | radio shadow "+outage+" ms | corruption "+corruption+" ms");
   System.out.println("Duplicate challenges blocked "+duplicateTests+"/"+duplicateTests+" | automatic runs "+complete+"/"+(onset.length*repeats)+" | loopback UDP only");
   System.out.println("Script-derived labels only. Independent sensitivity, false-positive rate and field impact remain unvalidated.");
   check(detected*100>=95*positives&&falseAlarms*100<=5*negative&&worstDetection<=3000,"scripted detection targets");
   check(received*100>=99*sent&&worstNormal<=1000&&normalAlerts>0&&duplicateTests>0&&complete==onset.length*repeats,"delivery and automation targets");
 }
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 static void tests()throws Exception{
  int[] counts={1,0,0,1,1,0,2,1,1,0};
  try(var e=new Engine(0)){
   for(int id=0;id<10;id++){
     e.reset(id);e.until(e.end());
     System.out.println(Engine.fmt("%02d %-23s TX %2d RX %2d  cases %d  gaps %d  retry %d  CRC fail %d  ACK %d  desk delay %4d ms",id+1,Engine.TITLE[id],e.tx,e.rx,e.cases.size(),e.deskGaps.size(),e.retries,e.bad,e.ack,e.latency));
     check(e.cases.size()==counts[id],"case count");check(e.queue.isEmpty(),"unacknowledged message");
     check(e.air.isEmpty(),"frames in flight");check(e.deskGaps.size()==(id==7?1:0),"gaps");
     if(counts[id]>0){check(e.latency>=(id==7?240:440)&&e.ack>=counts[id]*2,"delivery");check(e.recent().type().equals(id==7?"DEPART":id==4?"ROLL":"IMPACT"),"trigger");}
     if(id==0)check(e.recent().corroborated()==1&&e.latency==440,"local observation");
     if(id==2)check(e.gateOut==2&&e.tags==2&&e.seen[1]!=null&&e.seen[0]!=null,"parallel");
     if(id==3)check(e.drops>0&&e.retries>=2&&e.latency>4500,"radio loss");
     if(id==6)check(e.recent().stamp()-e.firstTx==1500,"separate alerts");
     if(id==8)check(e.bad==1&&e.duplicates==1&&e.lostAck&&e.retries==2,"corruption");
     if(id==1||id==5||id==9)check(e.gateOut==1,"normal exit");
     if(id==7)check(e.deskGaps.contains(0)&&e.seen[0].stamp()<9700&&e.recent().departure(),"silent departure");
     if(id==0)check(e.csv().contains("PM1|IMPACT|0|2")&&e.csv().contains("PM1|IMPACT|2|3"),"wire payload");
   }
   Drive.load(); Drive d=new Drive(e);d.start(0);e.until(11280);check(d.slow(),"auto slow motion");
   d.render();d.act("tab1");check(d.tab==1,"log");d.render();d.act("tab2");d.render();
   d.act("sel1");check(e.scene==1&&!d.pause&&d.tab==0,"scenario selection");
   e.until(e.end());check(d.sessionCsv().contains("Guardrail impact")&&d.sessionCsv().contains("Viewpoint stop"),"export archive");
   d.act("next");check(e.scene==2&&e.ms==0,"next");d.act("pause");check(d.pause,"pause");
   d.act("prev");d.act("speed");check(d.rate==3&&!d.pause,"speed");
   for(int scene:new int[]{2,6}){
     d.start(scene);
     while(e.ms<e.end()){
       var a=e.cars[0];var b=e.cars[1];
       if(!a.ended&&!b.ended)
         check(!d.laneLabel(a,d.loc(a)).intersects(d.laneLabel(b,d.loc(b))),"label overlap at "+e.ms);
       e.step();
     }
   }
   d.start(2);d.act("tab3");d.act("tagTest");d.act("apply");e.until(e.end());
   check(e.gateOut==2&&e.tags==1&&e.info.contains("V42"),"optional missed tag");
   d.start(Engine.PASS);e.until(e.end());
   check(e.tags==2&&!e.missV42Tag,"miss confined to drive 03");
   d.start(2);d.act("tab3");d.act("tagTest");d.act("apply");e.until(e.end());
   check(e.tags==2&&e.info.isEmpty(),"restored tag reads");
   d.start(2);e.until(500);d.act("tab3");d.act("adjust0+");d.render();d.act("tab0");
   check(e.ms==500&&d.starts[2][0]==0,"cancel preview");
   d.act("tab3");d.setSize(1152,720);
   var graphics=new java.awt.image.BufferedImage(1152,720,1).createGraphics();
   try{d.paintComponent(graphics);}finally{graphics.dispose();}
   for(int type:new int[]{java.awt.event.MouseEvent.MOUSE_PRESSED,java.awt.event.MouseEvent.MOUSE_DRAGGED,java.awt.event.MouseEvent.MOUSE_RELEASED}){
     int x=type==java.awt.event.MouseEvent.MOUSE_PRESSED?800:1090;
     d.dispatchEvent(new java.awt.event.MouseEvent(d,type,System.currentTimeMillis(),0,x,352,1,false));
   }
   check(d.draft[1]==100&&d.draft[0]==0,"scaled slider");
   d.act("apply");
   check(e.ms==0&&e.cars[1].s==100&&e.sample(e.cars[1],"BEACON").pos()==1000,"custom fix");
   d.act("next");d.act("prev");check(e.cars[1].s==100,"saved start");
   d.act("tab3");d.act("defaults");d.act("apply");check(e.cars[1].s==0,"reset start");
   for(int id=0;id<10;id++){
     d.start(id);
     for(int mask=1;mask<(1<<e.cars.length);mask++){
       d.act("tab3");
       for(var car:e.cars)d.draft[car.id]=(mask&(1<<car.id))!=0?e.startLimit():0;
       d.act("apply");
       while(e.ms<e.end()){
         if(e.cars.length==2){
           var a=e.cars[0];var b=e.cars[1];
           if(!a.ended&&!b.ended)check(!d.laneLabel(a,d.loc(a)).intersects(d.laneLabel(b,d.loc(b))),"custom labels");
         }
         e.step();
       }
       check(e.cases.size()==counts[id]&&e.queue.isEmpty()&&e.air.isEmpty(),"custom delivery "+id);
       check(e.deskGaps.size()==(id==7?1:0)&&e.gaps.size()==(id==7?1:0),"custom gaps "+id);
     }
   }
   for(int id=0;id<10;id++){
     d.start(id);
     for(int mask=0;mask<(1<<e.cars.length);mask++){
       for(boolean advanced:new boolean[]{false,true}){
         d.act("tab3");d.act("speedMode");
         for(var car:e.cars){
           d.draft[car.id]=advanced?e.startLimit():0;
           d.draftSpeed[car.id]=(mask&(1<<car.id))==0?e.minSpeed():e.maxSpeed();
         }
         d.act("apply");
         for(var car:e.cars)check(e.sample(car,"BEACON").speed()==Math.round(d.draftSpeed[car.id]*100/36.0),"speed payload");
         e.until(e.end());
         check(e.cases.size()==counts[id]&&e.queue.isEmpty()&&e.air.isEmpty(),"speed alerts "+id);
         check(e.deskGaps.size()==(id==7?1:0),"speed coverage "+id);
         if(id==1||id==2||id==5||id==9)check(e.gateOut==e.cars.length&&e.tags==e.gateOut,"slow exit "+id);
         if(id==8)check(e.bad==1&&e.duplicates==1,"speed CRC");
       }
     }
   }
   d=new Drive(e);d.start(2);d.act("live");e.until(2500);
   var lead=e.cars[0];var other=e.cars[1];
   double oldPosition=lead.s;
   String history=e.csv();
   d.act("trim0+");
   check(e.ms==2500&&lead.s==oldPosition&&e.csv().startsWith(history)&&lead.target==514&&other.target==504,"continuous live change");
   d.setSize(1152,720);
   graphics=new java.awt.image.BufferedImage(1152,720,1).createGraphics();
   try{d.paintComponent(graphics);}finally{graphics.dispose();}
   for(int type:new int[]{501,506,502}){
     d.dispatchEvent(new java.awt.event.MouseEvent(d,type,System.currentTimeMillis(),0,type==501?940:832,586,1,false));
   }
   check(other.target==360&&lead.target==514&&e.ms==2500,"live slider");
   e.step();check(other.v<14&&other.v>=13.94,"bounded speed change");
   e.until(5000);check(other.v==10&&lead.s>other.s&&e.tx>5&&e.csv().contains("target 36.0"),"independent motion and trace");
   d.act("replay");check(e.cars[0].target==504&&e.cars[1].target==504,"replay restores setup");
   for(int id=0;id<10;id++){
     d.start(id);
     for(int t:new int[]{1200,3800,7200,9800,10800,13400,17000}){
       e.until(t);
       for(var c:e.cars){
         int previous=c.target;boolean locked=!e.adjustable(c);
         e.liveSpeed(c,c.target==e.minSpeed()?e.maxSpeed():e.minSpeed());
         if(locked)check(c.target==previous,"locked car");
       }
     }
     e.until(e.end());
     check(e.cases.size()==counts[id]&&e.queue.isEmpty()&&e.air.isEmpty(),"live alerts "+id);
     check(e.deskGaps.size()==(id==7?1:0),"live coverage "+id);
     if(id==1||id==2||id==5||id==9)check(e.gateOut==e.cars.length&&e.tags==e.gateOut,"live exit "+id);
     if(id==8)check(e.bad==1&&e.duplicates==1,"live CRC");
   }
   d.act("demo");
   for(int scene:new int[]{0,1,3,8,7}){
     check(e.scene==scene,"demo order");e.until(e.end());d.render();d.advance();
   }
   check(!d.tour&&d.demoIndex<0&&e.scene==7,"demo finish");
   for(int variant=0;variant<4;variant++){
     d.act("sel10");
     var a=e.cars[0];var b=e.cars[1];
     check(a.offset==b.offset&&a.s>b.s,"same lane start");
     while(e.ms<e.end()){
       if(variant==1&&e.ms==3000)e.liveSpeed(b,360);
       if(variant==2&&e.phase==Engine.Phase.OUT)e.liveSpeed(b,360);
       if(variant==3&&e.phase==Engine.Phase.RETURN){e.liveSpeed(a,600);e.liveSpeed(b,360);}
       e.step();
       if(!a.ended&&!b.ended){
         if(b.s<300-Engine.ARC)check(b.offset==0,"pass before exit straight");
         check(Math.abs(a.s-b.s)>8||Math.abs(a.offset-b.offset)>4,"car overlap "+e.ms);
         check(!d.laneLabel(a,d.loc(a)).intersects(d.laneLabel(b,d.loc(b))),"pass labels");
       }
     }
     if(variant==0)check(e.phase==Engine.Phase.AHEAD&&b.offset==0,"return after pass "+e.phase);
     if(variant==1)check(e.phase==Engine.Phase.FOLLOW,"no speed advantage");
     if(variant==2)check(e.phase==Engine.Phase.BEHIND&&b.offset==0,"cancelled pass "+e.phase);
     check(e.gateOut==2&&e.tags==2&&e.cases.isEmpty()&&e.gaps.isEmpty()&&e.air.isEmpty(),"pass delivery");
     System.out.println("11 Same-lane overtake   variant "+variant+"   "+e.phase+"   exits "+e.gateOut);
   }
   d.start(6);e.until(e.end());d.act("tab4");d.render();
   check(e.reports.size()==2&&d.sessionCsv().contains("SIMULATED REVIEW"),"report export");
   var straightImpact=new LowRateReplay.Detector();
   var residualSlide=new LowRateReplay.Detector();
   var normalStop=new LowRateReplay.Detector();
   var glitch=new LowRateReplay.Detector();
   var unevenBrake=new LowRateReplay.Detector();
   for(int i=0;i<4;i++){
     check(straightImpact.accept(new LowRateReplay.Reading(i<2?54:4,0,0,0,0))==(i==3),"straight impact confirmation");
     check(residualSlide.accept(new LowRateReplay.Reading(i<2?30:2.5,0,0,0,0))==(i==3),"low speed slide");
     check(!normalStop.accept(new LowRateReplay.Reading(i<2?26:0,0,0,0,0)),"brake to standstill");
     check(!glitch.accept(new LowRateReplay.Reading(i==2?0:54,0,0,0,0)),"one-sample speed dropout");
     check(!unevenBrake.accept(new LowRateReplay.Reading(70-14*i,0,20,0,0)),"uneven braking");
   }
   for(double yaw:new double[]{-4,0,4}){
     var fading=new LowRateReplay.Detector();
     var settled=new LowRateReplay.Detector();
     for(int i=0;i<4;i++){
       double speed=i<2?32:i==2?2.4:1.2;
       double turn=i==2?yaw:0;
       check(fading.accept(new LowRateReplay.Reading(speed,0,0,0,turn))==(i==3&&yaw!=0),"fading slide with yaw evidence");
       check(!settled.accept(new LowRateReplay.Reading(i==3?0:speed,0,0,0,turn)),"braking to rest with yaw");
     }
   }
   var brakingTurn=new LowRateReplay.Detector();
   var bump=new LowRateReplay.Detector();
   var flatSpeed=new LowRateReplay.Detector();
   var gradual=new LowRateReplay.Detector();
   boolean fallback=false;
   for(int i=0;i<10;i++){
     check(!brakingTurn.accept(new LowRateReplay.Reading(60-4*i,0,0,0,35)),"yaw during braking");
     check(!bump.accept(new LowRateReplay.Reading(60-4*i,0,i==2?40:0,0,0)),"single spike");
     check(!flatSpeed.accept(new LowRateReplay.Reading(60,0,25,25,0)),"rotation alone");
     fallback|=gradual.accept(new LowRateReplay.Reading(60-3*i,i,0,0,30));
   }
   check(fallback,"longer window retained");
   var stream=new LowRateReplay.Stream();
   var now=java.time.LocalDateTime.of(2026,1,1,0,0);
   int reviews=0;
   for(int i=0;i<20;i++){
     var sample=new LowRateReplay.Reading(Math.max(0,60-5*i),i,25,0,0);
     if(stream.accept(now.plusSeconds(i),sample)){check(i==3,"three-second review");reviews++;}
   }
   check(reviews==1,"one review per low-rate event");
   check(!stream.accept(now.plusSeconds(25),new LowRateReplay.Reading(0,70,30,0,0)),"gap resets evidence");
   try{stream.accept(now.plusSeconds(25),new LowRateReplay.Reading(0,70,30,0,0));throw new AssertionError("duplicate timestamp");}
   catch(IllegalArgumentException expected){}
   departureControls();acceptance();
   System.out.println("PASS - scripted targets, UDP, detection, retries, CRC, reports, UI, live speeds, overtaking and guided demo.");
  }
 }
 public static void main(String[] args)throws Exception{tests();}
}
