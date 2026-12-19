package pat;

import java.util.*;
import java.util.function.Consumer;

/** Channel-specific index. Consumers receive only records explicitly published to that channel. */
public record PatProcess(String id, String station, int columns, List<Slot> slots,
                         Map<String,String> metrics, Set<Channel> channels) {
    public enum Channel { BOOK, SCENE, TOOLTIP, JEI, REI, EMI, EXPORT }
    public enum Role { INPUT, OUTPUT, CATALYST, BYPRODUCT, EMPTY }
    public enum Medium { ITEM, FLUID, TAG }
    public record Slot(Role role,Medium medium,List<String> options,int amount,int wear,double probability) {
        public Slot {
            options=List.copyOf(options);
            if(role!=Role.EMPTY&&(options.isEmpty()||amount<=0)||wear<0||!(probability>=0&&probability<=1))
                throw new IllegalArgumentException("Invalid process slot");
        }
        public String alternative(long millis) {
            return options.isEmpty()?"-":options.get(Math.floorMod(millis/1750,options.size()));
        }
        public static Slot item(Role role,String encoded,String ns) {
            if(encoded.equals("-"))return new Slot(Role.EMPTY,Medium.ITEM,List.of(),0,0,1);
            String[] parts=encoded.split("\\*");
            var ids=Arrays.stream(parts[0].split("\\|")).map(x->x.contains(":")?x:ns+":"+x).toList();
            return new Slot(role,Medium.ITEM,ids,parts.length==1?1:Integer.parseInt(parts[1]),0,1);
        }
    }
    public PatProcess {
        slots=List.copyOf(slots); metrics=Map.copyOf(metrics); channels=Set.copyOf(channels);
        if(columns<0||columns>32||slots.size()>512)throw new IllegalArgumentException("Invalid process shape");
    }
    public static final class Catalog {
        private final EnumMap<Channel,Map<String,PatProcess>> published=new EnumMap<>(Channel.class);
        public Catalog(Iterable<PatProcess> source) {
            for(var p:source)for(var c:p.channels)
                if(published.computeIfAbsent(c,k->new LinkedHashMap<>()).putIfAbsent(p.id,p)!=null)
                    throw new IllegalArgumentException("Duplicate "+p.id+" in "+c);
        }
        public List<PatProcess> list(Channel c){return List.copyOf(published.getOrDefault(c,Map.of()).values());}
        public List<PatProcess> uses(Channel c,String id) {
            return list(c).stream().filter(p->p.station.equals(id)||p.slots.stream().anyMatch(s->
                    (s.role==Role.INPUT||s.role==Role.CATALYST)&&s.options.contains(id))).toList();
        }
        public void send(Channel c,Consumer<PatProcess> adapter){list(c).forEach(adapter);}
    }
}
