import java.awt.image.BufferedImage;
class PaintBench {
 public static void main(String[] args)throws Exception{
  Drive.load();
  try(Engine e=new Engine(0)){
   Drive d=new Drive(e);e.until(11280);
   var g=new BufferedImage(1440,900,1).createGraphics();
   for(int i=0;i<3;i++){
    long t=System.nanoTime();
    for(int j=0;j<50;j++)d.paintScene(g);
    System.out.println((System.nanoTime()-t)/5e7+" ms/frame");
   }
   g.dispose();
  }
 }
}
