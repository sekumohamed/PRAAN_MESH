import java.io.*;
import java.awt.image.*;
import javax.imageio.*;
class Render {
 public static void main(String[] args)throws Exception{
   Drive.load();
   try(Engine e=new Engine(0)){
     Drive d=new Drive(e);
     if(args.length==0){
       d.start(7);e.until(15000);
       ImageIO.write(d.render(),"png",new File("qa/departure.png"));
       d.act("tab4");ImageIO.write(d.render(),"png",new File("qa/departure-report.png"));
       d.start(6);e.until(e.end());d.act("tab4");
       ImageIO.write(d.render(),"png",new File("qa/reports.png"));
       d.start(Engine.PASS);d.live=true;
       for(int time:new int[]{8500,23200,26900}){
         e.until(time);
         ImageIO.write(d.render(),"png",new File("qa/overtake-"+time+".png"));
       }
       d.live=false;
       d.start(2);d.act("tab3");d.draft[0]=65;d.draft[1]=32;
       ImageIO.write(d.render(),"png",new File("qa/positions.png"));
       d.act("speedMode");d.draftSpeed[0]=420;d.draftSpeed[1]=560;
       ImageIO.write(d.render(),"png",new File("qa/speeds.png"));
       d.start(2);e.until(15600);
       ImageIO.write(d.render(),"png",new File("qa/parallel-return.png"));
       e.until(e.end());ImageIO.write(d.render(),"png",new File("qa/parallel-exit.png"));
       int[][] frames={{0,6400},{0,11280},{0,11460},{0,11560},{0,11640},{0,12800},{2,6200},{4,18000},{7,15000},{3,15000},{1,11000},{6,16700},{8,16000}};
       for(int[] frame:frames){d.start(frame[0]);e.until(frame[1]);ImageIO.write(d.render(),"png",new File("qa/drive"+frame[0]+"-"+e.ms+".png"));}
       for(int i=1;i<=2;i++){d.tab=i;ImageIO.write(d.render(),"png",new File("qa/tab"+i+".png"));}
     }else{
        var stream=new BufferedOutputStream(System.out,4000000);
        for(String arg:args){d.start(Integer.parseInt(arg));for(double j=0;j<e.end()+4000;j+=d.slow()?12.5:100){
            e.until((int)j);BufferedImage image=d.render();
            stream.write(((DataBufferByte)image.getRaster().getDataBuffer()).getData());
        }}stream.flush();
     }
   }
 }
}
