import java.io.*;
import java.nio.file.*;
import java.util.*;

class ExternalCheck {
 record Point(double speed,double tilt){}
 // Replay speed and tilt through the shipped Car.step. Scene 9 has no scripted
 // manoeuvres. Setting cruise directly bypasses the user-control slew limiter.
 static String replay(Point[] trace,boolean linear){
   Engine.Car car=new Engine.Car(0);
   car.v=trace[0].speed;
   Arrays.fill(car.speedHist,car.v);
   int t=0;
   for(int j=1;j<trace.length;j++){
     Point a=trace[j-1],b=trace[j];
     for(int tick=1;tick<=50;tick++){
       double f=linear?tick/50.0:(tick==50?1:0);
       double v=a.speed+f*(b.speed-a.speed);
       car.roll=a.tilt+f*(b.tilt-a.tilt);
       car.target=(int)Math.round(v*36);
       // Engine clamps the difference to 0.05 m/s. Feed its exact
       // nearest supported cruise increment (0.1 km/h).
       car.cruise=car.target/36.;
       t+=Engine.DT;
       car.step(9,t,Double.POSITIVE_INFINITY);
       if(!car.reason.isEmpty())return car.reason;
     }
   }
   return "NONE";
 }
 public static void main(String[] args)throws Exception{
   if(Engine.DT!=20)throw new AssertionError();
   try(var data=Files.newBufferedReader(Path.of("../../sample-data/external.csv"));
       var labels=Files.newBufferedReader(Path.of("../../sample-data/episodes.csv"));
       var out=Files.newBufferedWriter(Path.of("external-predictions.csv"))){
     data.readLine();labels.readLine();
     out.write("episode,vehicle,event,positive,linear,hold\n");
     int offset=0,count=0;
     for(String line;(line=labels.readLine())!=null;){
       String[] entry=line.split(",");
       if(Integer.parseInt(entry[0])!=offset)throw new AssertionError();
       Point[] trace=new Point[Integer.parseInt(entry[1])];
       for(int i=0;i<trace.length;i++){
         String[] row=data.readLine().split(",");
         trace[i]=new Point(Double.parseDouble(row[2])/3.6,Double.parseDouble(row[11]));
         offset++;
       }
       out.write((++count)+","+entry[2]+","+entry[3]+","+entry[4]+","+replay(trace,true)+","+replay(trace,false)+"\n");
     }
     if(count!=2640||offset!=222002||data.readLine()!=null)throw new AssertionError();
   }
 }
}
