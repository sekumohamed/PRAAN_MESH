import java.util.*;
class ExitCheck {
 public static void main(String[] args)throws Exception{
   int[] expected={0,1,2,0,0,1,0,0,0,1,2};
   try(Engine e=new Engine(0)){
     for(int id=0;id<expected.length;id++){
       for(int variant=0;variant<3;variant++){
         e.reset(id);
         if(variant>0){
           for(var c:e.cars){
             boolean ahead=c.id==variant-1;
             e.place(c,ahead?e.startHigh(c.id):e.startLow(c.id));
             e.setCruise(c,ahead?e.maxSpeed():e.minSpeed());
           }
           e.prepareFollow();
         }
         while(e.ms<e.end()){
           e.step();
           int crossed=0;
           for(var c:e.cars)if(c.s>=300)crossed++;
           if(e.tags!=crossed||e.gateOut!=crossed)throw new AssertionError(id+" at "+e.ms);
         }
         if(e.tags!=expected[id])throw new AssertionError(id);
         for(var c:e.cars){
           long reads=e.logs.stream().filter(l->l.label().equals("GATE B")&&l.detail().startsWith(Engine.NODES[c.id])&&l.detail().contains("tag read")).count();
           if(reads!=(c.ended?1:0))throw new AssertionError("identity "+id);
         }
       }
       System.out.printf("%02d %-23s %d/%d PASS (3 runs)%n",id+1,Engine.TITLE[id],e.tags,e.gateOut);
     }
   }
 }
}
