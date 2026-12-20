import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Streaming, one-second telemetry. No interpolation, event IDs or label inputs. */
final class LowRateReplay {
    record Reading(double kmh, double tilt, double gx, double gy, double gz) {
        double rotation(){return Math.hypot(Math.hypot(gx,gy),gz);}
    }
    static final class Detector {
        final Deque<Reading> window=new ArrayDeque<>();
        boolean latched;
        int recovered;
        // Distinguish an isolated speed step from progressive braking. Wait
        // one more sample to reject dropouts that immediately recover.
        boolean suddenLoss(){
            var recent=window.descendingIterator();
            Reading confirm=recent.next(),after=recent.next(),before=recent.next(),prior=recent.next();
            double loss=(before.kmh-after.kmh)/3.6;
            double retained=(before.kmh-confirm.kmh)/3.6;
            if(loss<4||retained<.8*loss)return false;
            boolean steadyApproach=Math.abs(prior.kmh-before.kmh)<=3.6;
            boolean levelAfter=Math.abs(confirm.kmh-after.kmh)<=3.6;
            // A low-rotation strike can leave a slow residual slide. Require
            // motion at both samples to distinguish a settled stop.
            boolean rolling=Math.min(after.kmh,confirm.kmh)>=1.8;
            double yawChange=Math.abs(after.gz-before.gz);
            // A slide may decay below 0.5 m/s during confirmation. Require
            // a stronger speed step and a yaw disturbance from a quiet approach.
            boolean fadingSlide=loss>=8 && after.kmh>=1.8 && confirm.kmh>=.9
                && confirm.kmh<after.kmh && Math.abs(before.gz-prior.gz)<2 && yawChange>=3;
            return yawChange>=25 || (steadyApproach &&
                (loss>=9 || (levelAfter && ((loss>=6 && rolling) || fadingSlide))));
        }
        // Three consecutive seconds of braking with repeated pitch/roll
        // motion. Ignore yaw here so a turn during braking is insufficient.
        boolean rapidChange(){
            var recent=window.descendingIterator();
            Reading end=recent.next(),later=end;
            int disturbed=0;
            boolean pitchMotion=false;
            for(int i=0;i<4;i++){
                Reading r=i==0?end:recent.next();
                if(i>0&&r.kmh<=later.kmh)return false;
                if(Math.hypot(r.gx,r.gy)>=12)disturbed++;
                if(Math.abs(r.gy)>=10)pitchMotion=true;
                later=r;
            }
            // Repeated bumps during a stop can shake one axis without
            // a sustained change in attitude.
            return disturbed>=2&&(later.kmh-end.kmh)/3.6>=1.8
                &&(Math.abs(end.tilt)-Math.abs(later.tilt)>=1||pitchMotion);
        }
        boolean accept(Reading r){
            if(latched){
                recovered=r.kmh>=30&&r.rotation()<10&&Math.abs(r.tilt)<5?recovered+1:0;
                if(recovered<4)return false;
                latched=false;recovered=0;window.clear();
            }
            window.addLast(r);
            if(window.size()>11)window.removeFirst();
            if(window.size()<4)return false;
            if(suddenLoss()||rapidChange()){latched=true;return true;}
            if(window.size()<5)return false;
            Reading base=window.getFirst();
            int rotating=0;
            for(Reading sample:window)if(sample.rotation()>=20)rotating++;
            // A slowing vehicle alone, or a tilt spike alone, is insufficient.
            double loss=(base.kmh-r.kmh)/3.6;
            if(loss<6||Math.abs(r.tilt-base.tilt)<4||rotating<2)return false;
            latched=true;
            return true;
        }
    }
    static class Stream {
        LocalDateTime last;
        Detector detector=new Detector();
        boolean accept(LocalDateTime time,Reading r){
            if(last!=null&&!time.isAfter(last))throw new IllegalArgumentException("Unordered timestamps");
            if(last!=null&&!time.equals(last.plusSeconds(1)))detector=new Detector();
            last=time;
            return detector.accept(r);
        }
    }
    static final DateTimeFormatter FORMAT=DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(java.time.format.ResolverStyle.STRICT);
    static double number(String value){
        double x=Double.parseDouble(value);
        if(!Double.isFinite(x))throw new IllegalArgumentException("Non-finite measurement");
        return x;
    }
    static void run(Path source,PrintWriter out)throws IOException{
        Map<String,Stream> streams=new HashMap<>();
        try(var rows=Files.newBufferedReader(source)){
            String header=rows.readLine();
            if(header==null)throw new IOException("Missing CSV header");
            List<String> columns=Arrays.asList(header.split(",",-1));
            int[] ix=java.util.stream.Stream.of("timestamp","vehicle_id","speed","tilt_angle","gyro_x","gyro_y","gyro_z")
                .mapToInt(columns::indexOf).toArray();
            for(int i:ix)if(i<0)throw new IOException("Missing 1 Hz telemetry columns");
            out.println("row,vehicle_id,timestamp,alert");
            int row=0;
            for(String line;(line=rows.readLine())!=null;row++){
                String[] fields=line.split(",",-1);
                try{
                    if(fields.length!=columns.size())throw new IllegalArgumentException("Column count");
                    String id=fields[ix[1]];
                    if(!id.matches("[a-zA-Z0-9_][a-zA-Z0-9_.-]*"))throw new IllegalArgumentException("Vehicle ID");
                    var time=LocalDateTime.parse(fields[ix[0]],FORMAT);
                    Reading r=new Reading(number(fields[ix[2]]),number(fields[ix[3]]),number(fields[ix[4]]),
                        number(fields[ix[5]]),number(fields[ix[6]]));
                    if(r.kmh<0)throw new IllegalArgumentException("Negative speed");
                    if(streams.computeIfAbsent(id,k->new Stream()).accept(time,r))
                        out.println(row+","+id+","+fields[ix[0]]+",REVIEW");
                }catch(RuntimeException ex){throw new IOException("Invalid CSV line "+(row+2),ex);}
            }
            out.flush();
            if(out.checkError())throw new IOException("Unable to write alerts");
        }
    }
}
