package patgui;

import com.google.gson.Gson;
import java.io.*;
import java.util.*;
import java.util.function.Predicate;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import pat.PatProcess;
import pat.PatTimeline;
import pat.PatResources;

/** Resource book with a legacy grid importer. Only unlocked pages reach the screen. */
public final class Manual {
    public record Part(String type,String text,String target,List<String> items,double value) {
        public Part {
            items=items==null?List.of():List.copyOf(items);
            text=Objects.requireNonNullElse(text,"");
            target=Objects.requireNonNullElse(target,"");
        }
    }
    public record Page(String key,String title,String body,String[] items,String kind,String chapter,
                       String id,String requires,List<Part> parts) {
        public Page {
            items=items==null?new String[0]:items;
            body=Objects.requireNonNullElse(body,"");
            parts=parts==null?List.of():List.copyOf(parts);
        }
    }
    public record Recipe(int count,String station,String[] items,String info,boolean secret) {}
    public record Book(Page[] pages,LinkedHashMap<String,Recipe[]> recipes,Map<String,String> names,int version) {}
    final Map<String,String> parents=new LinkedHashMap<>();
    final Map<String,Double> values=new HashMap<>();
    public Manual progress(String key,double value){values.put(id(key),(double)pat.PatLayout.fraction(value));return this;}
    private record Tree(Map<String,String> parents){}
    final Map<String,Page> pages=new LinkedHashMap<>();
    final Map<String,List<PatProcess>> recipes=new LinkedHashMap<>();
    final Map<String,List<String>> uses=new HashMap<>();
    final Map<String,String> labels=new HashMap<>(),articles=new HashMap<>(),index=new LinkedHashMap<>();
    final Map<String,List<String>> diagrams=new HashMap<>();
    final Map<String,PatProcess> demonstrations=new HashMap<>();
    public Manual demonstrate(String key,PatProcess process){
        if(!process.channels().contains(PatProcess.Channel.SCENE))return this;
        if(demonstrations.putIfAbsent(id(key),process)!=null)throw new IllegalArgumentException("Duplicate process cue "+key);
        return this;
    }
    private final Map<String,java.util.concurrent.CompletableFuture<PatTimeline>> scenes=new HashMap<>();
    private final PatResources<String,PatTimeline> assets=new PatResources<>(net.minecraft.Util.backgroundExecutor(),
        key->PatTimeline.parse(read(ResourceLocation.parse(key),262144)));
    private static volatile long revision;
    private long observed;
    @net.neoforged.fml.common.EventBusSubscriber(modid="pat",value=net.neoforged.api.distmarker.Dist.CLIENT,
            bus=net.neoforged.fml.common.EventBusSubscriber.Bus.MOD)
    public static final class Reload {
        @net.neoforged.bus.api.SubscribeEvent
        public static void after(net.neoforged.neoforge.client.event.ModelEvent.BakingCompleted event){revision++;}
    }
    PatTimeline scene(String key){
        if(observed!=revision){
            observed=revision;
            scenes.clear();
        }
        scenes.computeIfAbsent(key,s->assets.refresh(s).whenComplete((result,error)->{
            if(error!=null)org.slf4j.LoggerFactory.getLogger("PAT").error("Scene {} failed",s,error);
        }));
        return assets.current(key).orElse(null);
    }
    boolean failed(String key){return scenes.get(key)!=null&&scenes.get(key).isCompletedExceptionally();}

    PatTheme theme=PatTheme.PAPER;
    final Map<String,PatTheme> pagesTheme=new HashMap<>();
    public Manual theme(PatTheme value){theme=Objects.requireNonNull(value);return this;}
    public Manual theme(String article,PatTheme value){pagesTheme.put(id(article),Objects.requireNonNull(value));return this;}
    final String namespace,title;
    final ResourceLocation source;
    public Manual(ResourceLocation source,String title,Predicate<String> unlocked) {
        this.source=source;
        this.title=title;
        namespace=source.getNamespace();
        var raw=read(source,4194304);
        var book=new Gson().fromJson(raw,Book.class);
        var nesting=new Gson().fromJson(raw,Tree.class).parents();
        if(nesting!=null)nesting.forEach((k,v)->parents.put(id(k),id(v)));
        if(book.version<0||book.version>1)throw new IllegalArgumentException("Unknown manual version");
        if(book.names!=null)labels.putAll(book.names);
        var visible=new LinkedHashMap<String,Page>();
        for(Page page:book.pages){
            String k=pageId(page);
            if(page.requires!=null&&!unlocked.test(page.requires)&&!Discovery.matches(page.requires))continue;
            if(visible.putIfAbsent(k,page)!=null)throw new IllegalArgumentException("Duplicate article "+k);
        }
        visible.forEach((key,page)->{
            var path=new HashSet<String>();
            for(String a=key;a!=null;a=parents.get(a)){
                if(!visible.containsKey(a))return;
                if(!path.add(a)||path.size()>16)throw new IllegalArgumentException("Invalid chapter tree "+key);
            }
            add(page);
        });
        if(book.recipes!=null)book.recipes.forEach((key,variants)->{
            int i=0;
            for(var variant:variants) {
                if(variant.secret)continue;
                var slots=new ArrayList<PatProcess.Slot>();
                for(String s:variant.items)slots.add(PatProcess.Slot.item(PatProcess.Role.INPUT,s,namespace));
                slots.add(PatProcess.Slot.item(PatProcess.Role.OUTPUT,key+"*"+variant.count,namespace));
                process(new PatProcess(id(key)+"/"+i++,variant.station,3,slots,Map.of("info",variant.info),Set.of(PatProcess.Channel.BOOK)));
            }
        });
        if(pages.isEmpty())throw new IllegalArgumentException("No visible pages");
    }
    private static String read(ResourceLocation key,int limit) {
        try(var stream=Minecraft.getInstance().getResourceManager().open(key)){
            var b=stream.readNBytes(limit+1);
            if(b.length>limit)throw new IOException("Oversized "+key);
            return new String(b,StandardCharsets.UTF_8);
        }catch(IOException ex){throw new UncheckedIOException(ex);}
    }
    public Manual diagram(String kind,String... rows){diagrams.put(kind,List.of(rows));return this;}
    private String pageId(Page p){return id(p.id!=null?p.id:"article/"+p.key.replace("@",""));}
    public Manual add(Page p){
        String key=pageId(p);
        ResourceLocation.parse(key);
        if(pages.putIfAbsent(key,p)!=null)throw new IllegalArgumentException("Duplicate article "+key);
        labels.put(key,tr(p.title));
        var words=new StringBuilder(key+" "+tr(p.title)+" "+tr(p.body)+" "+Objects.toString(p.chapter,""));
        for(String s:p.items)if(!s.equals("-"))for(String option:PatProcess.Slot.item(PatProcess.Role.INPUT,s,namespace).options())
            words.append(" ").append(option).append(" ").append(label(option));
        for(Part part:p.parts){
            if(part.type.equals("link"))continue;
            words.append(" ").append(tr(part.text)).append(" ").append(String.join(" ",part.items));
        }
        index.put(key,words.toString().toLowerCase(Locale.ROOT));
        return this;
    }
    public void bind(String item,String article){
        if(pages.containsKey(id(article)))articles.put(id(item),id(article));
    }
    public void process(PatProcess p){
        if(!p.channels().contains(PatProcess.Channel.BOOK))return;
        for(var slot:p.slots())if(slot.role()==PatProcess.Role.OUTPUT)for(String key:slot.options()){
            var variants=recipes.computeIfAbsent(key,k->new ArrayList<>());
            variants.add(p);
            index.merge(key,(key+" "+label(key)+" "+p.station()+" "+p.metrics()+" "+p.slots().stream()
                    .flatMap(s->s.options().stream()).toList()).toLowerCase(Locale.ROOT),(a,b)->a+" "+b);
            for(var s:p.slots())if(s.role()==PatProcess.Role.INPUT||s.role()==PatProcess.Role.CATALYST)
                for(String option:s.options())usage(option,key);
            if(p.station().contains(":"))usage(p.station(),key);
        }
    }
    /** Enrich matching legacy cards without changing their order or adding recipes to the index. */
    public int link(PatProcess p,Predicate<PatProcess> match){
        if(!p.channels().contains(PatProcess.Channel.BOOK))return 0;
        var input=p.slots().stream().filter(s->s.role()==PatProcess.Role.INPUT&&s.medium()==PatProcess.Medium.ITEM).toList();
        if(input.isEmpty())return 0;
        int linked=0;
        for(var output:p.slots())if(output.role()==PatProcess.Role.OUTPUT){
            var list=recipes.get(output.options().getFirst());
            if(list==null)continue;
            for(int i=0;i<list.size();i++){
                var old=list.get(i);
                if(!old.station().equals(p.station())||old.columns()!=3)continue;
                var oldInputs=old.slots().stream().filter(s->s.role()==PatProcess.Role.INPUT).toList();
                var out=old.slots().getLast();
                if(oldInputs.size()!=input.size()||out.amount()!=output.amount())continue;
                boolean same=true;
                for(int n=0;n<input.size();n++){
                    var a=oldInputs.get(n);var b=input.get(n);
                    if(a.amount()!=b.amount()||Collections.disjoint(a.options(),b.options())){same=false;break;}
                }
                if(!same)continue;
                if(!match.test(old))continue;
                var metrics=new LinkedHashMap<>(p.metrics());
                if(!old.metrics().getOrDefault("info","").isEmpty())metrics.putIfAbsent("•",old.metrics().get("info"));
                list.set(i,new PatProcess(p.id(),p.station(),p.columns(),p.slots(),metrics,p.channels()));
                for(var s:p.slots())if(s.role()==PatProcess.Role.CATALYST)for(var k:s.options())usage(k,output.options().getFirst());
                linked++;
            }
        }
        return linked;
    }
    private void usage(String item,String key){
        var list=uses.computeIfAbsent(item,k->new ArrayList<>());
        if(!list.contains(key))list.add(key);
    }
    static String tr(String s){return s.startsWith("$")?Component.translatable(s.substring(1)).getString():s;}
    String id(String raw){return raw.contains(":")?raw:namespace+":"+raw;}
    ItemStack item(String key,int count){return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id(key))),count);}
    String label(String key){return labels.computeIfAbsent(key,k->item(k,1).getHoverName().getString());}
    public void open(String target){
        var mc=Minecraft.getInstance();
        mc.setScreen(new ManualScreen(mc.screen,this,target==null?null:articles.getOrDefault(id(target),id(target))));
    }
    public void catalog(){var mc=Minecraft.getInstance();mc.setScreen(new ManualScreen(mc.screen,this,"!catalog"));}
}
