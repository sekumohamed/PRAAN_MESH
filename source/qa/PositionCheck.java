import java.awt.event.*;
import java.awt.image.*;
class PositionCheck {
 static Drive d;
 static void click(int x,int y){
   var g=new BufferedImage(1152,720,1).createGraphics();
   d.paintComponent(g);g.dispose();
   for(int event:new int[]{MouseEvent.MOUSE_PRESSED,MouseEvent.MOUSE_RELEASED})
    d.dispatchEvent(new MouseEvent(d,event,System.currentTimeMillis(),0,(int)Math.round(x*.8),(int)Math.round(y*.8),1,false));
 }
 public static void main(String[] args)throws Exception{
   Drive.load();
   try(var e=new Engine(6)){
    d=new Drive(e);d.setSize(1152,720);
    e.until(3000);
    click(810,43);click(1179,279);click(1088,440);click(1360,226);
    Verify.check(d.tab==3&&d.draft[0]==11&&d.draft[1]==5&&e.ms==3000,"preview");
    click(1180,720);
    Verify.check(e.ms==0&&e.cars[0].s==11&&e.cars[1].s==5,"apply");
    e.until(15000);
    click(510,43);
    Verify.check(d.tab==1&&e.cases.size()==2&&e.ack==4&&d.sessionCsv().contains("11 m past gate A")&&d.sessionCsv().contains("5 m past gate A"),"cases and trace");
    click(910,42);click(960,43);
    Verify.check(e.ms==0&&e.cars[0].s==11,"replay");
    click(810,43);click(1070,650);click(1280,650);
    Verify.check(d.tab==0&&d.starts[6][0]==11,"cancel");
    click(810,43);click(1070,650);click(1180,720);
    Verify.check(e.cars[0].s==0&&e.cars[1].s==0,"reset");
    System.out.println("PASS: scaled mouse clicks, 11 m / 5 m, two cases, four ACKs, log, CSV, replay, cancel and reset");
   }
 }
}
