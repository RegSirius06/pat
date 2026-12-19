package pat;

import java.util.*;
import java.util.function.Function;

/** Presentation-only schematic. The caller supplies authoritative per-cell comparisons. */
public record PatBlueprint(List<Cell> cells) {
    public enum Status {
        MATCH(0x56de73,"✓"),MISSING(0x50cafe,"□"),WRONG(0xf74547,"×"),
        TURN(0xffd344,"↻"),ALTERNATE(0xba82fc,"▣"),OPTIONAL(0xffffff,"┄");
        public final int rgb; public final String icon;
        Status(int rgb,String icon){this.rgb=rgb;this.icon=icon;}
    }
    public record Point(int x,int y,int z){
        public Point transform(int turns,boolean mirror,Point origin){
            int a=mirror?Math.negateExact(x):x,b=z;
            for(int i=0;i<Math.floorMod(turns,4);i++){int tmp=a;a=Math.negateExact(b);b=tmp;}
            return new Point(Math.addExact(origin.x,a),Math.addExact(origin.y,y),Math.addExact(origin.z,b));
        }
    }
    public record Cell(Point point,String block,List<String> substitutes,boolean optional){
        public Cell {
            substitutes=List.copyOf(substitutes);
            check(block);substitutes.forEach(Cell::check);
        }
        private static void check(String id){
            String[] parts=id.split(":",2);
            if(parts.length!=2)throw new IllegalArgumentException("Expected namespace:path");
            new PatAssets.Key(parts[0],parts[1]);
        }
    }
    public record Need(int required,int available,int missing){}
    public PatBlueprint{
        cells=List.copyOf(cells);
        if(cells.size()>65536||cells.stream().map(Cell::point).distinct().count()!=cells.size())
            throw new IllegalArgumentException("Overlapping or oversized plan");
    }
    public PatBlueprint view(Point offset,int turns,boolean mirror,int bottom,int top,Set<Point> hidden,double progress,boolean dismantle){
        int count=(int)Math.round(cells.size()*(dismantle?1-PatLayout.fraction(progress):PatLayout.fraction(progress)));
        return new PatBlueprint(cells.stream().limit(count).filter(c->c.point.y>=bottom&&c.point.y<=top&&!hidden.contains(c.point))
                .map(c->new Cell(c.point.transform(turns,mirror,offset),c.block,c.substitutes,c.optional)).toList());
    }
    public Map<String,Need> materials(Map<String,Integer> inventory,Function<Cell,Status> comparison){
        // Find an augmenting path through already assigned alternatives. A generic cell
        // must not consume the last exact item required by a more restrictive cell.
        var assigned=new LinkedHashMap<String,List<Cell>>();
        var missing=new TreeMap<String,Integer>();
        for(var c:cells){
            var status=Objects.requireNonNull(comparison.apply(c));
            if(c.optional||status==Status.ALTERNATE||status==Status.MATCH||status==Status.OPTIONAL||status==Status.TURN)continue;
            var queue=new ArrayDeque<Cell>();
            var reached=new HashMap<String,Cell>();
            var parent=new HashMap<Cell,String>();
            queue.add(c);
            String free=null;
            while(!queue.isEmpty()&&free==null){
                var current=queue.remove();
                for(int i=-1;i<current.substitutes.size();i++){
                    String id=i<0?current.block:current.substitutes.get(i);
                    int stock=inventory.getOrDefault(id,0);
                    if(stock<=0||reached.putIfAbsent(id,current)!=null)continue;
                    var used=assigned.computeIfAbsent(id,k->new ArrayList<>());
                    if(used.size()<stock){free=id;break;}
                    for(var prior:used){parent.put(prior,id);queue.add(prior);}
                }
            }
            if(free==null){missing.merge(c.block,1,Integer::sum);continue;}
            while(free!=null){
                var moved=reached.get(free);
                assigned.get(free).add(moved);
                free=parent.get(moved);
                if(free!=null)assigned.get(free).remove(moved);
            }
        }
        var counts=new LinkedHashMap<String,Need>();
        assigned.forEach((id,used)->counts.put(id,new Need(used.size(),used.size(),0)));
        missing.forEach((id,n)->{
            int found=assigned.getOrDefault(id,List.of()).size();
            counts.put(id,new Need(found+n,found,n));
        });
        return Map.copyOf(counts);
    }
    public String encode(){
        var out=new StringBuilder("patplan 1\n");
        for(var c:cells)out.append(c.point.x+" "+c.point.y+" "+c.point.z+" "+(c.optional?"?":"!")+" "+c.block+
                (c.substitutes.isEmpty()?"":" "+String.join(" ",c.substitutes))+"\n");
        return out.toString();
    }
    public static PatBlueprint parse(String text){
        text=text.replace("\r\n","\n");
        if(text.startsWith("\uFEFF"))text=text.substring(1);
        if(text.length()>8388608||!text.startsWith("patplan 1\n"))throw new IllegalArgumentException("Invalid plan header or size");
        var cells=new ArrayList<Cell>();
        for(String row:text.substring(10).lines().toList()){
            String[] fields=row.strip().split("\\s+");
            if(fields.length<5||!Set.of("?","!").contains(fields[3]))throw new IllegalArgumentException("Bad plan line "+(cells.size()+2));
            var pos=new Point(Integer.parseInt(fields[0]),Integer.parseInt(fields[1]),Integer.parseInt(fields[2]));
            if(Math.abs((long)pos.x)>32768||Math.abs((long)pos.y)>32768||Math.abs((long)pos.z)>32768||fields.length>69)
                throw new IllegalArgumentException("Invalid plan bounds on line "+(cells.size()+2));
            cells.add(new Cell(pos,fields[4],List.of(fields).subList(5,fields.length),fields[3].equals("?")));
        }
        return new PatBlueprint(cells);
    }
}
