import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.awt.event.*;
import java.io.*;
import java.nio.file.*;
import javax.swing.*;
import javax.imageio.ImageIO;
import java.util.*;
import java.util.List;
import static java.lang.Math.*;

public class Drive extends JPanel {
 static final int W=1440,H=900;
 static final Color BG=c(0x091117),CARD=c(0x111e27),BRD=c(0x24343f),DIM=c(0x96acba),WHITE=c(0xeff6f9),SEA=c(0x54e7be),BLUE=c(0x72b9ff),RED=c(0xff806f),GOLD=c(0xffc577);
 static Color c(int n){return new Color(n);}
 static Color alpha(Color a,int v){return new Color(a.getRed(),a.getGreen(),a.getBlue(),v);}
 static final double[] rates={.5,1,2,4};
 static Font[] font=new Font[3];static BufferedImage terrain;
 static class Hit {Rectangle box;String action;Hit(int x,int y,int w,int h,String a){box=new Rectangle(x,y,w,h);action=a;}}
 final ArrayList<Hit> hits=new ArrayList<>();
 final Engine e; Graphics2D g; int rate=2,tab=0,scroll=0,hold=0;boolean pause=false,tour=true,full=false;
 long timer=System.nanoTime();double debt=0,scale=1;int ox,oy;
 JFrame win; String message=""; long messageEnd;
 static void load()throws Exception{
    String[] ns={"DMSans_400Regular","DMSans_700Bold","DMMono_400Regular"};
    for(int i=0;i<3;i++)try(var in=Drive.class.getResourceAsStream("/"+ns[i]+".ttf")){font[i]=Font.createFont(Font.TRUETYPE_FONT,in);}
    // Composite the static map once, leaving moving overlays at display resolution.
    terrain=new BufferedImage(900,506,BufferedImage.TYPE_INT_RGB);
    Graphics2D map=terrain.createGraphics();
    try(var in=Drive.class.getResourceAsStream("/terrain.png")){
      quality(map);
      map.drawImage(ImageIO.read(in),0,0,900,506,null);
      map.setPaint(new GradientPaint(0,0,alpha(BG,245),0,86,alpha(BG,0)));
      map.fillRect(0,0,900,86);
      map.setPaint(new GradientPaint(0,396,alpha(BG,0),0,501,alpha(BG,219)));
      map.fillRect(0,396,900,110);
    }finally{map.dispose();}
 }
 Drive(Engine engine){
    e=engine;setBackground(BG);setFocusable(true);
    ToolTipManager.sharedInstance().registerComponent(this);
    MouseAdapter mouse=new MouseAdapter(){
      int dragging=-1;
      Engine.Car moving;
      public void mousePressed(MouseEvent m){
        moving=null;
        String h=which(m);
        if(h==null)return;
        if(h.startsWith("liveTrack")){
          int id=h.charAt(9)-'0';
          if(id<e.cars.length){moving=e.cars[id];mouseDragged(m);}
        }
        else if(h.startsWith("track")){dragging=h.charAt(5)-'0';mouseDragged(m);}
        else act(h);
      }
      public void mouseDragged(MouseEvent m){
        if(moving!=null&&live&&tab==0&&moving.id<e.cars.length&&moving==e.cars[moving.id]){
          double fraction=Engine.clip(((m.getX()-ox)/scale-1040)/278);
          e.liveSpeed(moving,e.minSpeed()+10*(int)round(fraction*(e.maxSpeed()-e.minSpeed())/10));
          repaint();
          return;
        }
        if(tab!=3||dragging<0||dragging>=e.cars.length)return;
        double x=(m.getX()-ox)/scale;
        double fraction=Engine.clip((x-996)/366);
        if(editSpeed)draftSpeed[dragging]=e.minSpeed()+10*(int)round(fraction*(e.maxSpeed()-e.minSpeed())/10);
        else draft[dragging]=e.startLow(dragging)+(int)round(fraction*(e.startHigh(dragging)-e.startLow(dragging)));
        repaint();
      }
      public void mouseReleased(MouseEvent m){dragging=-1;moving=null;}
    };
    addMouseListener(mouse);addMouseMotionListener(mouse);
    addMouseMotionListener(new MouseMotionAdapter(){public void mouseMoved(MouseEvent m){setCursor(Cursor.getPredefinedCursor(which(m)!=null?Cursor.HAND_CURSOR:Cursor.DEFAULT_CURSOR));}});
    addMouseWheelListener(m->{if(tab==1){scroll=max(0,min(max(0,e.logs.size()-14),scroll+m.getWheelRotation()*-3));repaint();}});
    addKeyListener(new KeyAdapter(){public void keyPressed(KeyEvent k){String cmd=switch(k.getKeyCode()){
       case KeyEvent.VK_P->"tab3";
       case KeyEvent.VK_V->"live";
       case KeyEvent.VK_SPACE->"pause";case KeyEvent.VK_RIGHT->"next";case KeyEvent.VK_LEFT->"prev";
       case KeyEvent.VK_R->"replay";case KeyEvent.VK_F,KeyEvent.VK_F11->"full";case KeyEvent.VK_L->"tab1";
       case KeyEvent.VK_ESCAPE->tab!=0?"tab0":full?"full":"none";case KeyEvent.VK_S->"tab2";default->"none";};act(cmd);}});
 }
 public String getToolTipText(MouseEvent m){
    String action=which(m);
    if(action==null)return null;
    return switch(action){
      case "prev"->"Previous drive (Left)";
      case "next"->"Next drive (Right)";
      case "pause"->(tab!=0?"Return to playback":e.ms>=e.end()?"Replay":pause?"Resume":"Pause")+" (Space)";
      case "replay"->"Restart this drive (R)";
      case "speed"->"Change speed. At 2x, incident transfers slow to 0.25x.";
      case "tour"->"Start the next drive automatically when this one ends";
      case "save"->"Export the latest run of each visited drive";
      case "full"->"Toggle full screen (F)";
      case "tab1"->"Pause to inspect messages (L)";
      case "tab2"->"Choose a drive (S)";
      case "tab3"->"Set starting positions and vehicle speeds (P)";
      case "live"->"Switch between live speed controls and signal activity (V)";
      default->null;
    };
 }
 String which(MouseEvent m){int x=(int)((m.getX()-ox)/scale),y=(int)((m.getY()-oy)/scale);for(var h:hits)if(h.box.contains(x,y))return h.action;return null;}
 void hit(int x,int y,int w,int h,String action){hits.add(new Hit(x,y,w,h,action));}
 final Map<Integer,String> traces=new TreeMap<>();
 final int[][] starts=new int[Engine.TITLE.length][2];
 int[] draft=new int[2];
 final int[][] speeds=new int[Engine.TITLE.length][2];
 {for(int[] pair:speeds)Arrays.fill(pair,Engine.DEFAULT_SPEED);
  starts[Engine.PASS][0]=20;speeds[Engine.PASS]=new int[]{360,600};}
 int[] draftSpeed=new int[2];
 boolean editSpeed;
 boolean simulateMiss,draftMiss;
 boolean live;
 final int[] demoOrder={0,1,3,8,7};
 int demoIndex=-1;
 void advance(){
    if(demoIndex<0){start(e.scene+1);return;}
    if(demoIndex+1<demoOrder.length)start(demoOrder[++demoIndex]);
    else{demoIndex=-1;tour=false;repaint();}
 }
 void start(int id){
    if(e.ms>0)traces.put(e.scene,e.csv());
    e.reset(Math.floorMod(id,starts.length),simulateMiss);
    for(var car:e.cars){
      e.place(car,starts[e.scene][car.id]);
      e.setCruise(car,speeds[e.scene][car.id]);
    }
    e.prepareFollow();
    pause=false;tab=scroll=hold=0;debt=0;timer=System.nanoTime();
 }
 void act(String cmd){
    if(cmd.equals("live")){
      if(tab==0){live=!live;repaint();}
      return;
    }
    if(cmd.startsWith("trim")){
      int id=cmd.charAt(4)-'0';
      if(tab==0&&live&&id<e.cars.length){
        var car=e.cars[id];
        e.liveSpeed(car,max(e.minSpeed(),min(e.maxSpeed(),car.target+(cmd.endsWith("+")?10:-10))));
        repaint();
      }
      return;
    }
    if(cmd.startsWith("sel")||cmd.equals("prev")||cmd.equals("next")||cmd.equals("tour"))demoIndex=-1;
    if(cmd.startsWith("tab")){
      tab=cmd.charAt(3)-48;scroll=0;
      if(tab==3){draft=starts[e.scene].clone();draftSpeed=speeds[e.scene].clone();editSpeed=false;draftMiss=simulateMiss;}
    }
    else if(tab==3&&cmd.startsWith("adjust")){
      int id=cmd.charAt(6)-'0';
      int step=cmd.endsWith("+")?1:-1;
      if(editSpeed)draftSpeed[id]=max(e.minSpeed(),min(e.maxSpeed(),draftSpeed[id]+step));
      else draft[id]=max(e.startLow(id),min(e.startHigh(id),draft[id]+step));
    }
    else if(cmd.startsWith("sel")){start(Integer.parseInt(cmd.substring(3)));}
    else switch(cmd){
      case "demo"->{demoIndex=0;tour=true;rate=2;start(demoOrder[0]);}
      case "positionMode"->editSpeed=false;
      case "speedMode"->editSpeed=true;
      case "defaults"->{
        if(editSpeed)draftSpeed=e.scene==Engine.PASS?new int[]{360,600}:new int[]{Engine.DEFAULT_SPEED,Engine.DEFAULT_SPEED};
        else draft=new int[]{e.startLow(0),0};
      }
      case "tagTest"->{if(tab==3&&e.scene==2)draftMiss=!draftMiss;}
      case "apply"->{if(tab==3){
        starts[e.scene]=draft.clone();speeds[e.scene]=draftSpeed.clone();
        if(e.scene==2)simulateMiss=draftMiss;
        start(e.scene);
      }}
      case "pause"->{if(tab!=0){tab=0;pause=false;}else if(e.ms>=e.end())start(e.scene);else pause=!pause;}
      case "prev"->start(e.scene-1);case "next"->start(e.scene+1);case "replay"->start(e.scene);
      case "speed"->rate=(rate+1)%4;case "tour"->tour=!tour;
      case "up"->scroll=min(max(0,e.logs.size()-14),scroll+14);
      case "down"->scroll=max(0,scroll-14);
      case "full"->{if(win!=null){full=!full;win.dispose();win.setUndecorated(full);win.setVisible(true);win.setExtendedState(full?JFrame.MAXIMIZED_BOTH:JFrame.NORMAL);if(!full)win.setLocationRelativeTo(null);requestFocusInWindow();}}
      case "save"->save();
      case "sensorCsv"->replaySensors();
    }
    timer=System.nanoTime();repaint();
 }
 String sessionCsv(){
    var snapshots=new TreeMap<>(traces);snapshots.put(e.scene,e.csv());
    StringBuilder all=new StringBuilder("drive,time_ms,stage,detail,frame\n");
    for(var entry:snapshots.entrySet())entry.getValue().lines().skip(1).forEach(line->all.append(Engine.TITLE[entry.getKey()]).append(",").append(line).append("\n"));
    return all.toString();
 }
 boolean slow(){
   if(rate!=2)return false;
   for(int i=e.logs.size()-1;i>=0;i--){
     var log=e.logs.get(i);if(e.ms-log.ms()>740)break;
     if((log.label().equals("TX")||log.label().equals("RETRY"))&&(log.raw().startsWith("PM1|IMPACT|")||log.raw().startsWith("PM1|ROLL|")||log.raw().startsWith("PM1|DEPART|")))return true;
   }return false;
 }
 boolean readingSensors;
 void replaySensors(){
   if(readingSensors)return;
   var choose=new JFileChooser();
   choose.setDialogTitle("Choose a 1 Hz sensor CSV");
   var sample=new File("source/qa/external.csv");
   if(sample.isFile())choose.setSelectedFile(sample.getAbsoluteFile());
   if(choose.showOpenDialog(this)!=JFileChooser.APPROVE_OPTION)return;
   var path=choose.getSelectedFile().toPath();
   readingSensors=true;
   new SwingWorker<String,Void>(){
     protected String doInBackground()throws Exception{
       var buffer=new StringWriter();
       LowRateReplay.run(path,new PrintWriter(buffer));
       return buffer.toString();
     }
     protected void done(){
       readingSensors=false;repaint();
       boolean wasPaused=pause;pause=true;
       try{
         String result=get();
         var area=new JTextArea(result,16,54);
         area.setEditable(false);area.setCaretPosition(0);
         area.setFont(new Font(Font.MONOSPACED,Font.PLAIN,14));
         JOptionPane.showMessageDialog(Drive.this,new Object[]{
           (result.lines().count()-1)+" possible incidents for review",
           "One-second sensor replay only. Alert counts do not measure accuracy.",
           new JScrollPane(area)},"1 Hz replay results",JOptionPane.PLAIN_MESSAGE);
       }catch(Exception ex){
         Throwable cause=ex.getCause()==null?ex:ex.getCause();
         JOptionPane.showMessageDialog(Drive.this,cause.getMessage(),"Cannot replay sensor CSV",JOptionPane.ERROR_MESSAGE);
       }finally{pause=wasPaused;timer=System.nanoTime();}
     }
   }.execute();
 }
 void save(){
    boolean before=pause;pause=true;
    try{var dialog=new JFileChooser();dialog.setSelectedFile(new File("H07-run-"+(1+e.scene)+"-"+System.currentTimeMillis()+".csv"));
       if(dialog.showSaveDialog(this)==JFileChooser.APPROVE_OPTION){
         var file=dialog.getSelectedFile().toPath();
         if(!Files.exists(file)||JOptionPane.showConfirmDialog(this,"Replace "+file.getFileName()+"?","Save trace",JOptionPane.YES_NO_OPTION)==0){
           Files.writeString(file,sessionCsv());message="Packet trace saved";messageEnd=System.currentTimeMillis()+3000;
         }
       }
    }catch(Exception ex){JOptionPane.showMessageDialog(this,ex.getMessage());}finally{pause=before;}
 }
 void clock(){
    long n=System.nanoTime();double diff=min(200,(n-timer)/1e6);timer=n;
    if(messageEnd!=0&&System.currentTimeMillis()>=messageEnd){messageEnd=0;repaint();}
    if(!pause&&tab==0){
      int previous=e.ms;
      if(e.ms==e.end()){if(tour&&(hold+=max(1,(int)diff))>=(demoIndex>=0?4000:2300))advance();}
      else{debt+=diff*(slow()?.25:rates[rate]);try{while(debt>=20&&e.ms<e.end()){e.step();debt-=20;}}catch(IOException err){pause=true;JOptionPane.showMessageDialog(this,err.toString());}}
      if(previous!=e.ms||pause)repaint();
    }
 }
 static void quality(Graphics2D g){
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
 }
 void box(int x,int y,int w,int h,int r,Color bg){g.setColor(bg);g.fillRoundRect(x,y,w,h,r*2,r*2);}
 void ring(int x,int y,int w,int h,int r,Color col){g.setColor(col);g.setStroke(new BasicStroke(1));g.drawRoundRect(x,y,w,h,r*2,r*2);}
 void panel(int x,int y,int w,int h){box(x,y,w,h,18,CARD);ring(x,y,w,h,18,BRD);}
 void dot(double x,double y,double r,Color col){g.setColor(col);g.fill(new Ellipse2D.Double(x-r,y-r,2*r,2*r));}
 void line(double x,double y,double X,double Y,float w,Color col){g.setColor(col);g.setStroke(new BasicStroke(w,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));g.draw(new Line2D.Double(x,y,X,Y));}
 void poly(Color col,int... vals){Path2D p=new Path2D.Double();p.moveTo(vals[0],vals[1]);for(int i=2;i<vals.length;i+=2)p.lineTo(vals[i],vals[i+1]);p.closePath();g.setColor(col);g.fill(p);}
 final Font[][] sizes=new Font[3][64];
 Font face(int size,int style){
    if(size>=sizes[style].length)return font[style].deriveFont((float)size);
    if(sizes[style][size]==null)sizes[style][size]=font[style].deriveFont((float)size);
    return sizes[style][size];
 }
 void text(int x,int y,String s,int size,int style,Color col){g.setFont(face(size,style));g.setColor(col);g.drawString(s,x,y);}
 int width(String s,int size,int style){return (int)ceil(face(size,style).getStringBounds(s,g.getFontRenderContext()).getWidth());}
 void mid(int x,int y,String s,int size,int style,Color col){text(x-width(s,size,style)/2,y,s,size,style,col);}
 void right(int x,int y,String s,int size,int style,Color col){text(x-width(s,size,style),y,s,size,style,col);}
 void chip(int x,int y,String s,Color col){int w=width(s,13,2)+26;box(x,y,w,28,9,alpha(col,23));mid(x+w/2,y+19,s,13,2,col);}
 void button(int x,int y,int w,int h,String label,String cmd){hit(x,y,w,h,cmd);box(x,y,w,h,10,BRD);mid(x+w/2,y+h/2+5,label,15,1,WHITE);}
 void header(){
    box(32,22,42,42,13,SEA);
    g.setColor(BG);g.setStroke(new BasicStroke(4,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
    Path2D road=new Path2D.Double();road.moveTo(43,34);road.lineTo(54,34);road.curveTo(68,34,68,52,54,52);road.lineTo(44,52);g.draw(road);dot(43,34,3,BG);dot(43,52,3,BG);
    text(87,52,"PRAAN",26,1,WHITE);text(179,52,"Mesh",26,1,SEA);
    int[] loc={366,513,659};String[] labels={"Monitor","Packet log","Scenarios"};
    for(int i=0;i<3;i++){if(i==tab){box(loc[i]-65,22,130,42,11,BRD);dot(loc[i]-47,43,3.5,SEA);}mid(loc[i]+4,49,labels[i],17,1,i==tab?WHITE:DIM);hit(loc[i]-65,22,130,42,"tab"+i);}
    if(tab==0){
      button(737,22,151,42,"Drive setup","tab3");
      button(899,22,130,42,"Replay drive","replay");
    }
    else button(805,22,224,42,"Back to monitor  (Esc)","tab0");
    if(tab==0){
      hit(1040,22,124,42,"live");box(1040,22,124,42,10,live?BRD:SEA);
      mid(1102,49,live?"Show signals":"Live speed",15,1,live?WHITE:BG);
    }else{dot(1059,43,4,SEA);text(1072,48,"LOCAL UDP",14,2,SEA);}
    chip(1176,29,"SIMULATION",GOLD);
    button(1296,22,112,42,"Save CSV","save");line(32,83,1408,83,1,BRD);
 }
 int towerY(){return e.scene==4||e.scene==7?245:352;}
 double[] loc(Engine.Car car){
    double[] xy=Engine.pose(car.s);double off=-11.5-car.offset*4.6;
    return new double[]{125+xy[0]*4.6-sin(xy[2])*off,237+xy[1]*4.6+cos(xy[2])*off,xy[2]};
 }
 void car(Engine.Car a){
   if(a.ended)return;
   double[] p=loc(a);double x=p[0],y=p[1];Color col=a.sent||a.hit>=0?RED:a.id==0?SEA:BLUE;
   var transform=g.getTransform();g.translate(x,y);
   if(a.sent||a.hit>=0){double r=18+((e.ms%1400)/1400.0)*25;g.setColor(alpha(RED,115));g.setStroke(new BasicStroke(1.8f));g.draw(new Ellipse2D.Double(-r,-r,r*2,r*2));}
   g.rotate(p[2]+(a.hit>=0?-.36:0));dot(0,0,21,alpha(col,27));
   if(a.v>0){poly(alpha(WHITE,31),10,5,38,12,38,-12,10,-5);}
   box(-14,-8,32,19,6,alpha(BG,130));box(-15,-8,30,16,5,col);
   box(-9,-7,17,14,3,c(0x0c242c));box(-6,-6,10,12,2,col);
   if(a.roll>75){box(-12,-4,24,8,2,BG);line(-7,0,7,0,2,DIM);}
   line(-12,-5,-12,-3,2,RED);line(-12,3,-12,5,2,RED);dot(12,-5,1.5,WHITE);dot(12,5,1.5,WHITE);
   g.setTransform(transform);
   int xx=(int)x,yy=(int)y;
   int top=yy+(y>420||a.id==1?30:-45);
   if(y>281&&y<420){xx-=a.id==1?55:45;top=yy+(a.id==1?16:-39);}
   if(e.scene==1&&a.offset>5)top=yy+19;
   if(e.cars.length==2){
     Rectangle label=laneLabel(a,p);
     xx=label.x+25;top=label.y;
   }
   box(xx-25,top,50,23,7,BG);mid(xx,top+16,Engine.NODES[a.id],14,2,col);
 }
 // Keep each label on its own side of the road as the heading reverses.
 Rectangle laneLabel(Engine.Car a,double[] p){
   double side=a.id==0?1:-1;
   int x=(int)round(p[0]+side*48*sin(p[2]));
   int y=(int)round(p[1]-side*33*cos(p[2]));
   return new Rectangle(x-25,y-11,50,23);
 }
 void airLink(double x,double y,double xx,double yy,double u,Color col){
    g.setColor(alpha(col,110));g.setStroke(new BasicStroke(1.6f,0,0,1,new float[]{5,6},0));g.draw(new Line2D.Double(x,y,xx,yy));
    double a=x+(xx-x)*u,b=y+(yy-y)*u;dot(a,b,9,alpha(col,48));dot(a,b,4,col);
 }
 void evidence(){
   if(e.ms==e.end()){
     boolean alert=!e.cases.isEmpty(),gap=!e.deskGaps.isEmpty();
     Color color=alert?RED:gap?GOLD:SEA;
     String result=alert?(e.cases.size()==1?"1 case for review":"2 cases for review"):gap?"Coverage check needed":"No incident alert";
     String detail=alert?"Last alert to desk: "+e.latency+" ms":gap?"Lost contact alone cannot confirm a crash.":e.gateOut+" of "+e.cars.length+" vehicles exited";
     box(108,302,420,101,14,BG);ring(108,302,420,101,14,color);
     text(128,342,result,22,1,color);text(128,377,detail,16,0,WHITE);
     return;
   }
   Engine.Log latest=null;
   for(int j=e.logs.size()-1;j>=0;j--){
      var item=e.logs.get(j);
      if(item.label().equals("BIND")||item.label().equals("START")||item.label().startsWith("GATE"))continue;
      latest=item;break;
   }
   if(latest==null)return;
   String stage=latest.label(),title="Vehicle beacon",detail=latest.detail();Color ink=signalColor(stage);
   if(stage.equals("PASS"))title="Lane change";
   else if(stage.equals("SPEED"))title="Cruise speed changed";
   else if(stage.equals("RX"))title="Frame validated";
   else if(stage.equals("POST")||stage.equals("TRACK"))title="Roadside observation";
   else if(stage.equals("ACK"))title="Receipt confirmed";
   else if(stage.equals("RETRY"))title="Retransmitting";
   else if(stage.equals("TX"))title=detail.contains("ACK")?"Returning receipt":detail.contains("BEACON")?"Sending beacon":"Transmitting alert";
   else if(stage.equals("LOSS"))title="Packet lost";
   else if(stage.equals("REJECT"))title="Damaged packet";
   else if(stage.equals("DUP"))title="Duplicate ignored";
   else if(stage.equals("CASE"))title="Case opened";
   else if(stage.equals("CHECK"))title="Check coverage";
   else if(stage.equals("CLEAR"))title="Link restored";
   if(e.recent()!=null&&e.ms-latest.ms()>500){
      var f=e.recent();title="Recorded vehicle evidence";ink=RED;
      detail=f.type().equals("IMPACT")?Engine.fmt("Peak %.2f g   /   Speed loss %.1f m/s",f.peak()/100.,f.dv()/100.):"Side tilt "+f.roll()+" deg   /   Vehicle stopped";
      if(f.departure()){title="H07 roadside track";detail="Moving off road  /  Beacons lost";}
   }
   box(111,306,407,93,13,alpha(BG,222));ring(111,306,407,93,13,alpha(ink,66));
   dot(132,334,4,ink);text(147,340,title,18,1,ink);
   right(498,340,Engine.time(latest.ms()),14,2,DIM);text(132,375,detail,15,2,WHITE);
 }
 BufferedImage backdrop;
 double backdropScale;
 int backdropScene=-1;
 void background(){
    double zoom=g.getTransform().getScaleX();
    if(backdrop==null||backdropScale!=zoom||backdropScene!=e.scene){
      Graphics2D screen=g;
      backdrop=new BufferedImage((int)ceil(W*zoom),(int)ceil(H*zoom),BufferedImage.TYPE_INT_RGB);
      g=backdrop.createGraphics();
      try{
        quality(g);g.scale(zoom,zoom);
        box(0,0,W,H,0,BG);
        panel(954,100,454,235);panel(954,353,454,199);
        panel(954,570,454,214);panel(32,626,900,158);panel(32,804,1376,78);
        g.clip(new RoundRectangle2D.Double(32,100,900,506,36,36));
        g.drawImage(terrain,32,100,null);
        mapTitles();
        backdropScale=zoom;backdropScene=e.scene;
      }finally{g.dispose();g=screen;}
    }
    // Blit at device resolution, including on high-DPI displays.
    var transform=g.getTransform();
    g.setTransform(new AffineTransform());
    g.drawImage(backdrop,(int)round(transform.getTranslateX()),(int)round(transform.getTranslateY()),null);
    g.setTransform(transform);
 }
 void mapTitles(){
    text(55,136,Engine.TITLE[e.scene],24,1,WHITE);
    text(55,160,Engine.GOAL[e.scene],17,1,WHITE);
    right(750,136,"HAIRPIN 07  /  300 m",14,2,DIM);
 }
 void map(){
    Shape clip=g.getClip();g.clip(new RoundRectangle2D.Double(32,100,900,506,36,36));
    String v=tab!=0||pause?"PAUSED":e.ms>=e.end()?"COMPLETE":slow()?"SLOW MOTION":"RUNNING";
    box(773,116,137,32,10,alpha(BG,213));dot(789,132,4,pause?GOLD:SEA);text(802,137,v,14,2,WHITE);
    mid(125,189,"A  /  IN",14,2,WHITE);mid(125,526,"B  /  OUT",14,2,WHITE);
    if(e.cars[0].offset<3)mid(427,202,"VIEWPOINT",13,2,DIM);
    text(225,288,"Z1   /   APPROACH",14,2,alpha(WHITE,185));
    if(e.scene!=Engine.PASS)text(225,429,"Z3   /   RETURN",14,2,alpha(WHITE,185));
    text(604,357,"Z2",16,2,WHITE);
    for(var a:e.air)if(a.f().dst()==2||a.f().dst()<2){
       var p=loc(e.cars[a.f().car()]);double u=(e.ms-a.begin())/(double)(a.due()-a.begin());
       airLink(p[0],p[1],846,towerY(),a.f().dst()==2?u:1-u,a.drop()?GOLD:a.f().event()?RED:a.f().dst()==2?SEA:BLUE);
    }
    evidence();
    boolean hot=e.ms-e.lastPulse<2300;
    Color node=hot?RED:BLUE;g.translate(0,towerY()-352);
    dot(846,352,36,alpha(node,25));dot(846,352,26,BG);dot(846,349,4,node);
    for(int k:new int[]{9,15}){g.setStroke(new BasicStroke(2));g.setColor(node);g.drawArc(846-k,349-k,2*k,2*k,-45,90);g.drawArc(846-k,349-k,2*k,2*k,135,90);}
    line(846,350,841,365,2,node);line(846,350,851,365,2,node);
    mid(846,404,"H07",17,1,WHITE);mid(846,423,"RECEIVER",13,2,node);
    g.translate(0,352-towerY());for(var car:e.cars)car(car);
    box(53,546,857,43,12,alpha(BG,203));dot(74,568,4,SEA);
    text(87,573,"IN  "+e.gateIn+"     OUT  "+e.gateOut+"     TAGS READ  "+e.tags+"/"+e.gateOut,14,2,e.tags==e.gateOut?WHITE:GOLD);
    String s=e.info.isEmpty()?e.cars[0].ended?"Journey complete":e.scene==1&&e.cars[0].v<.8?"Stopped in the viewpoint bay":hot?"Post sensed sound and motion":e.cars[0].sent?"Vehicle alert transmitted":e.cars[0].hit>=0?"Checking for sustained stop":e.cars[0].v<.8?"Vehicle stationary":"Vehicle moving":e.info;
    if(e.trackers[0].alerted)s="H07 flagged a possible road departure";
    if(e.scene==Engine.PASS){
      s=switch(e.phase){
        case FOLLOW->e.gateOut>0?"Stayed in lane":"V42 following V17";
        case OUT->"V42 moving out";
        case ALONGSIDE->"V42 in passing lane";
        case RETURN->"V42 returning ahead";
        case AHEAD->"Pass complete   /   V42 ahead";
        case ABORT->"V42 returning behind V17";
        case BEHIND->"Pass cancelled   /   V17 ahead";
      };
      if(e.gateOut==0)s+=Engine.fmt("   /   Route gap %.1f m",abs(e.cars[0].s-e.cars[1].s));
    }
    right(891,573,s,16,1,e.info.isEmpty()?WHITE:GOLD);
    g.setClip(clip);ring(32,100,900,506,18,BRD);
 }
 void plot(int x,int y,int w,int h,double[] points,int idx,double maxVal,Color col){
   var path=new Path2D.Double();int size=points.length;
   for(int i=0;i<size;i++){
     double xx=x+(double)i*w/(size-1),yy=y+h-h*Engine.clip(points[(idx+i)%size]/maxVal);
     if(i==0)path.moveTo(xx,yy);else path.lineTo(xx,yy);
   }
   g.setColor(col);g.setStroke(new BasicStroke(2.4f));g.draw(path);var tail=path.getCurrentPoint();dot(tail.getX(),tail.getY(),3.5,col);
   path.lineTo(x+w,y+h);path.lineTo(x,y+h);path.closePath();g.setPaint(new GradientPaint(0,y,alpha(col,75),0,y+h,alpha(col,5)));g.fill(path);
 }
 void instruments(){
    Engine.Car a=e.cars[0];
    text(977,135,"Vehicle telemetry",21,1,WHITE);chip(1334,114,"V17",SEA);
    if(e.cars.length==2)right(1316,134,e.cars[1].ended?"V42 exited":Engine.fmt("V42 %.1f km/h",e.cars[1].v*3.6),14,2,BLUE);
    String[] vals={Engine.fmt("%.0f",a.v*3.6),Engine.fmt("%.2f",a.peak),Engine.fmt("%.0f",a.roll)};
    String[] names={"Speed","Peak shock","Roll angle"},units={"km/h","g","deg"};int[] xs={977,1121,1270};
    for(int i=0;i<3;i++){
      int x=xs[i];text(x,171,names[i],15,0,DIM);
      text(x,208,vals[i],33,1,i==1&&a.peak>=3.5||i==2&&a.roll>65?RED:WHITE);
      text(x+width(vals[i],33,1)+7,207,units[i],14,2,DIM);
    }
    for(int i=0;i<3;i++)line(977,230+30*i,1382,230+30*i,1,BRD);
    plot(977,230,405,60,a.speed,a.cursor,60,SEA);
    plot(977,230,405,60,a.acc,a.cursor,8,RED);
    dot(981,313,4,SEA);text(992,318,"Speed",14,0,DIM);dot(1067,313,4,RED);text(1079,318,"Shock",14,0,DIM);right(1382,318,"LAST 3.6 s",13,2,DIM);
 }
 String incidentTitle(Engine.Frame f){
    return f.departure()?"Possible road departure":f.type().equals("ROLL")?"Possible rollover":"Possible collision";
 }
 void desk(){
    if(!e.reports.isEmpty()){
      hit(954,353,454,199,"tab4");
      right(1294,387,"View reports  >",15,1,SEA);
    }
    var f=e.recent();Color tone=f!=null?RED:!e.deskGaps.isEmpty()?GOLD:SEA;
    text(977,388,"Response desk",21,1,WHITE);String badge=e.cases.size()+" OPEN";chip(1310,367,badge,tone);
    String title="Monitoring",l1="No incident packet received.",l2="Waiting for the H07 post.";
    if(f!=null){
       title=incidentTitle(f);
       if(e.cases.size()>1)title="Two separate alerts";
       l1=(e.cases.size()>1?"V17 + V42":f.ident())+"    /    "+Engine.sector(f.pos()/10.)+"    /    "+Engine.fmt("%.1f m",f.pos()/10.);
       l2=(f.corroborated()!=0?"Post signal nearby":"Vehicle evidence")+"   ·   "+Engine.fmt("%.2f s to desk",e.latency/1000.);
       if(f.departure())l2="H07 track + lost beacons   /   Estimated stop";
    }else if(!e.deskGaps.isEmpty()){title="Telemetry missing";l1="Check coverage and last known position.";l2="A lost link alone cannot confirm a crash.";}
    else if(e.gateOut==e.cars.length){title="Passage complete";l1="No vehicle alert reached the desk.";l2=e.tags==e.gateOut?"Gate B read all exit tags.":"V42 exit tag missed in test mode.";}
    box(975,407,410,124,12,alpha(tone,12));box(975,418,4,101,2,tone);
    text(995,444,title,24,1,tone);text(995,477,l1,17,1,WHITE);text(995,509,l2,15,0,DIM);
 }
 Color signalColor(String stage){return switch(stage){case "RX","ACK","CLEAR"->SEA;case "LOSS","REJECT","RETRY","CHECK","DUP"->GOLD;case "CASE","POST"->RED;default->BLUE;};}
 void liveControls(){
    text(977,604,"Live speed",21,1,WHITE);
    right(1383,603,"CURRENT / TARGET   km/h",13,2,DIM);
    for(var car:e.cars){
      int y=630+car.id*78;
      Color color=car.id==0?SEA:BLUE;
      text(978,y,Engine.NODES[car.id],16,1,color);
      if(!e.adjustable(car)){
        right(1382,y,car.ended?"Exited at gate B":e.ms>=e.end()?"Drive complete":"Incident in progress",16,1,DIM);
        continue;
      }
      right(1382,y,Engine.fmt("%.1f  /  %.1f",car.v*3.6,car.target/10.0),16,2,WHITE);
      int x=1040+(int)round(278.0*(car.target-e.minSpeed())/(e.maxSpeed()-e.minSpeed()));
      button(977,y+7,42,34,"-","trim"+car.id+"-");
      button(1340,y+7,42,34,"+","trim"+car.id+"+");
      line(1040,y+24,1318,y+24,6,BRD);line(1040,y+24,x,y+24,6,color);
      dot(x,y+24,9,color);hit(1022,y+4,315,41,"liveTrack"+car.id);
    }
    if(e.cars.length==1){
      text(978,716,"Drag to change speed during this drive.",16,1,WHITE);
      text(978,746,"Braking and scripted stops still apply.",16,0,DIM);
    }
 }
 void activity(){
    if(live){liveControls();return;}
    text(977,605,"Signal activity",21,1,WHITE);right(1384,603,"Open log  >",15,1,SEA);hit(1262,574,133,41,"tab1");
    int row=0;for(int i=e.logs.size()-1;i>=0&&row<5;i--){var l=e.logs.get(i);if(l.label().equals("BIND"))continue;
       int y=639+row*30;text(977,y,Engine.time(l.ms()),13,2,DIM);text(1057,y,l.label(),13,2,signalColor(l.label()));
       String d=l.detail();if(d.length()>32)d=d.substring(0,30)+"..";text(1127,y,d,14,0,WHITE);row++;}
 }
 void relay(){
    text(56,661,"Signal path",21,1,WHITE);
    right(908,660,"RETRIES  "+e.retries+"     LOST  "+e.drops+"     CRC ERRORS  "+e.bad,14,2,DIM);
    int[] x={152,477,799};String[] title={e.cars.length==1?"V17":"V17 + V42","H07 post","Desk"};
    String[] msg={e.tx+" sent",e.rx+" received",e.cases.size()+(e.cases.size()==1?" alert":" alerts")};
    for(int i=0;i<2;i++){
       int a=x[i]+85,b=x[i+1]-85;
       boolean pending=i==0&&(e.deskGaps.size()>0||e.tx>e.rx&&e.drops>0&&e.cases.isEmpty());
       boolean active=i==0?e.rx>0:e.forwarded>0;
       Color col=pending?GOLD:active?SEA:DIM;
       String label=i==0?(e.rssi==-99?"Awaiting RX":pending?"Signal loss":e.rssi+" dBm"):(e.forwarded>0?e.forwarded+" forwarded":"Standby");
       line(a,722,b,722,2,alpha(col,130));line(b-7,717,b,722,2,col);line(b-7,727,b,722,2,col);
       mid((a+b)/2,706,label,14,2,col);
       for(var p:e.air)if((p.f().src()==3||p.f().dst()==3?1:0)==i){
          boolean reverse=p.f().type().equals("ACK");double u=(e.ms-p.begin())/(double)(p.due()-p.begin());
          double px=a+(b-a)*(reverse?1-u:u);dot(px,722,10,alpha(col,71));dot(px,722,5,p.drop()?GOLD:WHITE);
       }
       String status=i==0?(e.firstTx>=0?e.queue.values().stream().anyMatch(q->q.f.src()<2)?"Awaiting ACK":"ACK received":"Beacon / 1 Hz"):e.forwarded==0?"On demand":e.queue.values().stream().anyMatch(q->q.f.src()==2)?"Awaiting ACK":"ACK received";
       mid((a+b)/2,748,status,14,0,DIM);
    }
    for(int i=0;i<3;i++){
       int z=x[i];box(z-75,682,150,81,13,c(0x192a35));
       mid(z,714,title[i],19,1,WHITE);mid(z,743,msg[i],15,2,i==2&&!e.cases.isEmpty()?RED:i==1?BLUE:SEA);
    }
 }
 void positions(){
    Shape clip=g.getClip();
    g.clip(new RoundRectangle2D.Double(32,100,900,506,36,36));
    g.drawImage(terrain,32,100,null);mapTitles();
    for(var actual:e.cars){
      Engine.Car preview=new Engine.Car(actual.id);
      e.place(preview,draft[actual.id]);
      preview.v=0;
      car(preview);
    }
    chip(54,550,"START PREVIEW",SEA);
    if(e.scene==2){
      hit(570,539,340,48,"tagTest");
      box(570,539,340,48,11,BG);
      ring(570,539,340,48,11,draftMiss?GOLD:BRD);
      text(586,569,"Simulate missed V42 exit tag",16,1,WHITE);
      right(892,569,draftMiss?"ON":"OFF",16,2,draftMiss?GOLD:DIM);
    }
    g.setClip(clip);
    panel(32,626,900,158);
    text(58,668,editSpeed?"Set each car's cruising speed":"Set the starting distance from gate A",23,1,WHITE);
    text(58,706,editSpeed?"Drag for whole km/h or use + and - for 0.1 km/h steps. Braking and stops still apply.":"Drag a slider or use + and - to move a car by one metre. Each car stays in its lane.",18,0,DIM);
    text(58,744,e.scene==Engine.PASS?"Closed course. V42 follows V17 until the exit straight. A speed change may prevent the pass.":editSpeed?"The playback rate below changes how fast you watch the drive.":"Switch to Speed to adjust how fast each car drives. Apply saves both settings.",18,0,DIM);
    panel(954,100,454,684);
    button(980,120,192,46,"Position","positionMode");
    button(1186,120,196,46,"Speed","speedMode");
    ring(editSpeed?1186:980,120,editSpeed?196:192,46,10,SEA);
    for(var a:e.cars){
      int i=a.id,y=236+i*161,value=editSpeed?draftSpeed[i]:draft[i];
      int low=editSpeed?e.minSpeed():e.startLow(i),high=editSpeed?e.maxSpeed():e.startHigh(i);
      Color color=i==0?SEA:BLUE;
      text(981,y,Engine.NODES[i],21,1,color);
      button(1170,y-28,42,38,"-","adjust"+i+"-");
      mid(1275,y,editSpeed?Engine.fmt("%.1f km/h",value/10.0):value+" m",editSpeed?15:19,2,WHITE);
      button(1340,y-28,42,38,"+","adjust"+i+"+");
      int x=996+(int)round(366.0*(value-low)/(high-low));
      line(996,y+43,1362,y+43,7,BRD);
      line(996,y+43,x,y+43,7,color);dot(x,y+43,11,color);
      hit(979,y+20,401,46,"track"+i);
      text(981,y+86,editSpeed?low/10+" km/h":low==0?"Gate A  /  0 m":low+" m",15,2,DIM);
      right(1382,y+86,editSpeed?high/10+" km/h":high+" m",15,2,DIM);
    }
    line(980,530,1382,530,1,BRD);
    text(980,571,"Apply restarts this drive. Your choices",17,0,WHITE);
    text(980,598,"stay with it until you close the app.",17,0,WHITE);
    button(980,630,192,46,editSpeed?"Reset speeds":"Reset positions","defaults");
    button(1186,630,196,46,"Cancel","tab0");
    hit(980,696,402,56,"apply");box(980,696,402,56,11,SEA);
    mid(1181,731,"Apply and restart",19,1,BG);
 }
 void scenarios(){
    text(38,142,"Choose a drive",31,1,WHITE);
    right(1186,138,"Impact, safe stop, signal loss, damaged packet and silent departure",16,0,DIM);
    hit(1204,106,204,46,"demo");box(1204,106,204,46,11,SEA);mid(1306,135,"Start 5-drive demo",16,1,BG);
    for(int i=0;i<Engine.TITLE.length;i++){
       int x=32+(i%2)*697,y=161+(i/2)*106;
       panel(x,y,679,96);if(i==e.scene)ring(x,y,679,96,18,SEA);
       chip(x+21,y+22,Engine.fmt("%02d",i+1),i==e.scene?SEA:BLUE);text(x+92,y+44,Engine.TITLE[i],23,1,WHITE);
       text(x+92,y+76,Engine.GOAL[i],17,0,DIM);text(x+630,y+62,">",24,1,SEA);
       hit(x,y,679,96,"sel"+i);
    }
    text(754,733,"11   /   Closed course",19,1,SEA);
    text(754,762,"No oncoming traffic. Try changing V42's speed.",17,0,DIM);
    button(1204,715,204,46,readingSensors?"Reading...":"Replay 1 Hz CSV","sensorCsv");
 }
 void reports(){
   text(36,143,"Control room reports",30,1,WHITE);
   right(1404,141,"Simulation paused   /   For review only   /   Save CSV includes all cases",17,0,DIM);
   int y=175;
   for(var report:e.reports){
     var f=report.event();
     panel(32,y,1376,278);
     chip(60,y+23,f.ident(),RED);
     text(196,y+46,incidentTitle(f),23,1,WHITE);
     right(1376,y+45,"H07   /   "+report.zone()+"   /   "+Engine.fmt("%.1f m from gate A",f.pos()/10.),19,2,SEA);
     line(60,y+72,1376,y+72,1,BRD);
     String[] names={"Peak shock","Speed loss","Roll angle","Speed at alert","Roadside cue"};
     String[] values={Engine.fmt("%.2f g",f.peak()/100.),Engine.fmt("%.2f m/s",f.dv()/100.),f.roll()+" deg",Engine.fmt("%.2f m/s",f.speed()/100.),f.corroborated()==0?"None":"Detected"};
     if(f.departure()){
       names=new String[]{"Evidence source","Vehicle beacons","Vehicle sensors","Tracked speed","Location basis"};
       values=new String[]{"H07 tracker","Missing","Unavailable",Engine.fmt("%.2f m/s",f.speed()/100.),"Estimated stop"};
     }
     for(int i=0;i<names.length;i++){
       text(60+i*265,y+116,names[i],17,0,DIM);
       text(60+i*265,y+155,values[i],24,1,WHITE);
     }
     line(60,y+187,1376,y+187,1,BRD);
     text(60,y+236,"Sent "+Engine.time(f.stamp())+"     /     Desk received "+Engine.time(report.received()),18,2,WHITE);
     right(1376,y+236,report.delay()+" ms to desk",19,1,report.delay()>1000?GOLD:SEA);
     y+=304;
   }
 }
 void logView(){
   text(34,139,"Packet log",30,1,WHITE);text(217,138,"Playback paused   /   Newest first   /   ACK confirms receipt only",16,0,DIM);
   button(1158,107,112,39,"Older","up");button(1285,107,120,39,"Newer","down");
   panel(32,164,1376,620);text(56,198,"TIME",14,2,DIM);text(175,198,"STAGE",14,2,DIM);text(276,198,"LINK / ACTION",14,2,DIM);text(648,198,"WIRE DATA   /   ASCII",14,2,DIM);
   for(int i=0;i<14;i++){
      int ix=e.logs.size()-1-scroll-i;if(ix<0)break;
      var l=e.logs.get(ix);int y=239+36*i;line(55,y-24,1384,y-24,1,BRD);
      text(56,y,Engine.time(l.ms()),15,2,DIM);text(175,y,l.label(),15,2,signalColor(l.label()));text(276,y,l.detail(),15,0,WHITE);
      if(l.label().equals("CASE")){
        text(648,y,"View control room reports  >",15,1,SEA);hit(640,y-22,275,32,"tab4");
      }else text(648,y,l.raw(),14,2,DIM);
   }
   line(55,731,1384,731,1,BRD);text(56,764,"PM1  /  type, source, destination, car, sequence, time, position, speed, peak, roll, speed loss, post cue, CRC32",15,0,DIM);
   right(1382,764,e.logs.size()+" entries",14,2,SEA);
 }
 void footer(){
   if(tab!=0)panel(32,804,1376,78);
   hit(52,818,45,48,"prev");hit(106,818,48,48,"pause");hit(167,818,45,48,"next");
   line(66,835,66,851,3,DIM);poly(DIM,82,834,69,843,82,852);
   dot(130,843,24,SEA);if(pause||tab!=0||e.ms>=e.end())poly(BG,124,833,124,853,140,843);else{box(122,834,5,18,2,BG);box(132,834,5,18,2,BG);}
   poly(DIM,181,834,194,843,181,852);line(197,835,197,851,3,DIM);
   text(230,838,Engine.TITLE[e.scene],19,1,WHITE);hit(221,810,280,65,"tab2");
   String subtitle=demoIndex>=0?"DEMO "+(demoIndex+1)+" / "+demoOrder.length:Engine.fmt("DRIVE %02d / %02d",e.scene+1,Engine.TITLE.length);text(230,861,subtitle,14,2,DIM);
   int x=502;line(x,843,889,843,6,BRD);double last=x+(889-x)*e.ms/(double)e.end();line(x,843,last,843,6,SEA);dot(last,843,6,WHITE);
   text(904,849,Engine.time(e.ms).substring(0,7)+" / "+Engine.time(e.end()).substring(0,7),14,2,DIM);
   button(1068,822,58,42,slow()?"0.25x":rate==0?"0.5x":(int)rates[rate]+"x","speed");
   button(1138,822,111,42,tour?"Auto: on":"Auto: off","tour");button(1261,822,125,42,full?"Window":"Full screen","full");
   if(System.currentTimeMillis()<messageEnd){box(554,698,332,54,16,SEA);mid(720,732,message,18,1,BG);}
 }
 void paintScene(Graphics2D canvas){
    g=canvas;quality(g);hits.clear();
    if(tab==0)background();else box(0,0,W,H,0,BG);
    header();
    if(tab==0){map();instruments();desk();activity();relay();}
    else if(tab==1)logView();else if(tab==3)positions();else if(tab==4)reports();else scenarios();
    footer();
 }
 public void paintComponent(Graphics canvas){
    super.paintComponent(canvas);scale=min(getWidth()/(double)W,getHeight()/(double)H);
    ox=(int)((getWidth()-W*scale)/2);oy=(int)((getHeight()-H*scale)/2);
    Graphics2D q=(Graphics2D)canvas.create();q.translate(ox,oy);q.scale(scale,scale);paintScene(q);q.dispose();
 }
 BufferedImage render(){var image=new BufferedImage(W,H,BufferedImage.TYPE_3BYTE_BGR);var gg=image.createGraphics();paintScene(gg);gg.dispose();return image;}
 void showApp(){
    win=new JFrame("PRAAN Mesh  |  Hairpin incident simulator");win.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);win.setContentPane(this);
    var bounds=GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    double z=min(1,min((bounds.width-44.0)/W,(bounds.height-85.0)/H));setPreferredSize(new Dimension((int)(W*z),(int)(H*z)));
    win.pack();win.setLocationRelativeTo(null);win.setVisible(true);requestFocusInWindow();timer=System.nanoTime();
    new javax.swing.Timer(33,a->clock()).start();
 }
 public static void main(String[] args)throws Exception{
    if(args.length==2&&args[0].equals("--replay-1hz")){
      LowRateReplay.run(Path.of(args[1]),new PrintWriter(System.out));return;
    }
    if(args.length>0&&args[0].equals("--test")){Verify.tests();return;}
    SwingUtilities.invokeLater(()->{try{load();new Drive(new Engine(0)).showApp();}
        catch(Exception ex){JOptionPane.showMessageDialog(null,"Unable to start the local simulator. "+ex,"PRAAN Mesh",JOptionPane.ERROR_MESSAGE);}});
 }
}
