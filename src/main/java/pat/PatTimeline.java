package pat;

import java.util.*;
import pat.PatTransform.Vec3;

/** Pure, seekable presentation. An event never owns a world, inventory or ticking entity. */
public record PatTimeline(int length, List<Event> events) {
    public enum Kind { BLOCK, ENTITY, ITEM, REMOVE, PARTICLE, SOUND, ARROW, LINE, LABEL, HIGHLIGHT, DISPLAY, PROCESS }
    public record Event(int start,int end,int layer,Kind kind,String key,Vec3 from,Vec3 to,String data) {
        public Vec3 at(double tick) {
            double u=PatLayout.fraction((tick-start)/(end-start));
            return from.add(to.subtract(from).times(u));
        }
    }
    public PatTimeline {
        if(length<1||length>72000||events.size()>2048)throw new IllegalArgumentException("Invalid timeline size");
        events=events.stream().sorted(Comparator.comparingInt(Event::start)).toList();
    }
    public static PatTimeline parse(String src) {
        if(src.length()>262144)throw new IllegalArgumentException("Scene exceeds 256K");
        var events=new ArrayList<Event>();
        int line=0, length=0;
        for(String row:src.lines().toList()) {
            line++;
            if(row.isBlank()||row.strip().startsWith("//"))continue;
            String[] a=row.strip().split("\\s+",12);
            try {
                if(length==0) {
                    if(a.length!=3||!a[0].equals("patscene")||!a[1].equals("1")||(length=Integer.parseInt(a[2]))<=0)
                        throw new IllegalArgumentException("Expected patscene 1 <ticks>");
                    continue;
                }
                if(a.length!=12)throw new IllegalArgumentException("Expected start end layer kind key xyz xyz data");
                int start=Integer.parseInt(a[0]),end=Integer.parseInt(a[1]),layer=Integer.parseInt(a[2]);
                if(invalidCount(a[3],a[11]))throw new IllegalArgumentException("Invalid item count");
                if(start<0||start>=end||end>length||layer<0||layer>31)throw new IllegalArgumentException("Time or layer out of range");
                Kind k=Kind.valueOf(a[3].toUpperCase(Locale.ROOT));
                if(switch(k){case BLOCK,ENTITY,ITEM,SOUND,PROCESS->true;default->false;}) {
                    String[] id=a[11].split("[*\\[]",2)[0].split(":",2);
                    if(id.length!=2)throw new IllegalArgumentException("Missing namespace");
                    new PatAssets.Key(id[0],id[1]);
                }
                events.add(new Event(start,end,layer,k,a[4],point(a,5),point(a,8),a[11]));
            } catch(IllegalArgumentException ex){throw new IllegalArgumentException("line "+line+": "+ex.getMessage(),ex);}
        }
        return new PatTimeline(length,events);
    }
    private static boolean invalidCount(String kind,String data){
        if(!kind.equalsIgnoreCase("item")||!data.contains("*"))return false;
        int n=Integer.parseInt(data.substring(data.indexOf('*')+1));
        return n<1||n>99999;
    }
    private static Vec3 point(String[] a,int i) {
        var p=new Vec3(Double.parseDouble(a[i]),Double.parseDouble(a[i+1]),Double.parseDouble(a[i+2]));
        if(!(p.dot(p)<=65536))throw new IllegalArgumentException("Outside scene");
        return p;
    }
    public List<Event> frame(double tick,int hidden) {
        var live=new LinkedHashMap<String,Event>();
        for(var e:events) {
            if(e.start>tick)break;
            if(e.kind==Kind.SOUND)continue;
            live.remove(e.key);
            if(e.kind!=Kind.REMOVE && tick<e.end && (hidden & 1<<e.layer)==0)live.put(e.key,e);
        }
        return List.copyOf(live.values());
    }
    public List<String> sounds(double previous,double now,int hidden) {
        return events.stream().filter(e->e.kind==Kind.SOUND&&e.start>previous&&e.start<=now&&(hidden&1<<e.layer)==0)
                .map(Event::data).limit(8).toList();
    }
    public int step(double now,int direction) {
        if(direction<0)return events.stream().mapToInt(Event::start).filter(i->i<now).max().orElse(0);
        return events.stream().mapToInt(Event::start).filter(i->i>now).min().orElse(length-1);
    }
}
