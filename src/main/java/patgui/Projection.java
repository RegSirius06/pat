package patgui;

import java.util.*;
import java.util.function.*;
import java.nio.file.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import pat.PatBlueprint;
import pat.PatBlueprint.*;

@EventBusSubscriber(modid="pat",value=Dist.CLIENT)
public final class Projection extends Screen {
    public interface Compare { Status check(LocalPlayer player,BlockPos pos,Cell cell); }
    private record Entry(PatBlueprint plan,Compare compare){}
    private static final Map<ResourceLocation,Entry> registry=new LinkedHashMap<>();
    private static Projection active;
    public static void register(ResourceLocation name,PatBlueprint plan,Compare compare){
        if(registry.putIfAbsent(name,new Entry(plan,compare))!=null)throw new IllegalArgumentException("Duplicate projection "+name);
    }
    public static void register(ResourceLocation name,PatBlueprint plan){register(name,plan,Projection::compare);}
    public static Status compare(LocalPlayer player,BlockPos pos,Cell cell){
        var state=player.level().getBlockState(pos);
        String actual=BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if(cell.block().equals(actual))return Status.MATCH;
        if(cell.substitutes().contains(actual))return Status.ALTERNATE;
        if(state.isAir()||state.canBeReplaced())return cell.optional()?Status.OPTIONAL:Status.MISSING;
        return Status.WRONG;
    }
    private final Object world;
    private BlockPos origin;
    private int selected,turns,layer=Integer.MAX_VALUE,offset;
    private long started;
    private boolean mirror,single,playing,reverse;
    private String message="";
    private List<PatOverlay.Ghost> ghosts=List.of();
    private List<String> materials=List.of();
    private final Set<Point> hidden=new HashSet<>();
    private final List<ResourceLocation> choices=new ArrayList<>(registry.keySet());
    private final Map<ResourceLocation,Entry> plans=new LinkedHashMap<>(registry);
    private final Path folder;
    private Projection(Minecraft mc,BlockPos origin){
        super(Component.translatable("patgui.projection"));
        this.origin=origin;world=mc.level;
        folder=mc.gameDirectory.toPath().resolve("config/pat/blueprints");
        if(Files.isDirectory(folder))try(var files=Files.list(folder)){
            for(var path:files.filter(p->p.getFileName().toString().matches("[a-z0-9_-]+\\.patplan")).sorted().limit(100).toList()){
                try{
                    if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>8388608)continue;
                    var id=ResourceLocation.parse("local:"+path.getFileName().toString().replace(".patplan",""));
                    var plan=PatBlueprint.parse(Files.readString(path));
                    if(plan.cells().isEmpty()||plan.cells().size()>1024)throw new IllegalArgumentException("1–1024 cells");
                    if(plans.putIfAbsent(id,new Entry(plan,Projection::compare))==null)choices.add(id);
                }catch(Exception ex){message=path.getFileName()+" • "+ex.getMessage();}
            }
        }catch(Exception e){message=e.getMessage();}
    }
    @SubscribeEvent public static void key(InputEvent.Key e){
        Minecraft mc=Minecraft.getInstance();
        if(e.getKey()!=org.lwjgl.glfw.GLFW.GLFW_KEY_F7||e.getAction()!=1||mc.screen!=null||mc.player==null)return;
        if(active!=null&&mc.level!=active.world)active=null;
        if(active==null||Screen.hasShiftDown()){
            BlockPos pos=mc.hitResult instanceof BlockHitResult h&&h.getType()==HitResult.Type.BLOCK?h.getBlockPos():mc.player.blockPosition();
            var next=new Projection(mc,pos);
            if(next.choices.isEmpty())return;
            active=next;
        }
        active.update(mc.player);mc.setScreen(active);
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        if(active==null)return;
        var mc=Minecraft.getInstance();
        if(mc.level!=active.world||mc.player==null){active=null;return;}
        if(active.playing||mc.player.tickCount%5==0)active.update(mc.player);
    }
    static List<PatOverlay.Ghost> ghosts(){return active==null||active.world!=Minecraft.getInstance().level?List.of():active.ghosts;}
    private Entry entry(){return plans.get(choices.get(selected));}
    private void update(LocalPlayer p){
        var data=entry();
        double progress=playing?Math.min(1,(net.minecraft.Util.getMillis()-started)/3000d):1;
        if(progress>=1)playing=false;
        var shown=data.plan.view(new Point(origin.getX(),origin.getY(),origin.getZ()),turns,mirror,
            single?layer:Integer.MIN_VALUE,layer,hidden,progress,reverse);
        List<PatOverlay.Ghost> result=new ArrayList<>();
        Map<Point,Status> status=new HashMap<>();
        for(var c:shown.cells()){
            var pt=c.point();
            var pos=new BlockPos(pt.x(),pt.y(),pt.z());
            var type=BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(c.block()));
            if(type.isEmpty()){message="? "+c.block();continue;}
            if(!p.level().hasChunkAt(pos))continue;
            var state=data.compare.check(p,pos,c);
            status.put(pt,state);result.add(new PatOverlay.Ghost(pos,type.get(),state));
        }
        ghosts=List.copyOf(result);
        var inventory=new HashMap<String,Integer>();
        for(int i=0;i<p.getInventory().getContainerSize();i++){
            var stack=p.getInventory().getItem(i);
            if(!stack.isEmpty())inventory.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),stack.getCount(),Integer::sum);
        }
        var rows=new ArrayList<String>();
        new TreeMap<>(shown.materials(inventory,c->status.getOrDefault(c.point(),Status.MISSING))).forEach((id,n)->{
            var b=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
            rows.add(b.getName().getString()+"   "+n.available()+"/"+n.required()+"   −"+n.missing());
        });
        materials=rows;offset=Math.clamp(offset,0,Math.max(0,rows.size()-4));
    }
    private void changeLayer(int delta){
        int[] levels=entry().plan.cells().stream().mapToInt(c->c.point().y()).distinct().sorted().toArray();
        if(levels.length==0)return;
        int idx=Arrays.binarySearch(levels,layer);if(idx<0)idx=levels.length-1;
        layer=levels[Math.floorMod(idx+delta,levels.length)];
    }
    private void export(){
        try{
            Files.createDirectories(folder);
            var path=folder.resolve("plan_"+System.currentTimeMillis()+".patplan");
            var out=entry().plan.view(new Point(0,0,0),turns,mirror,single?layer:Integer.MIN_VALUE,layer,hidden,1,false);
            if(out.cells().isEmpty())throw new IllegalStateException("Empty plan");
            Files.writeString(path,out.encode(),StandardOpenOption.CREATE_NEW);
            message=path.getFileName().toString();
        }catch(Exception ex){message=Objects.toString(ex.getMessage(),"I/O");}
    }
    private void button(int col,int row,String label,Runnable run){
        addRenderableWidget(Button.builder(Component.literal(label),b->{run.run();if(active!=null){update(minecraft.player);rebuildWidgets();}})
            .bounds(width/2-145+col*73,height/2-73+row*19,71,18).build());
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){
        button(0,0,"◀",()->select(-1));button(1,0,"▶",()->select(1));
        button(2,0,"R "+turns*90+"°",()->turns=(turns+1)%4);
        button(3,0,"M "+(mirror?"✓":"–"),()->mirror=!mirror);
        button(0,1,"X −",()->origin=origin.west());button(1,1,"X +",()->origin=origin.east());
        button(2,1,"Z −",()->origin=origin.north());button(3,1,"Z +",()->origin=origin.south());
        button(0,2,"Y −",()->origin=origin.below());button(1,2,"Y +",()->origin=origin.above());
        button(2,2,"Y −",()->changeLayer(-1));button(3,2,"Y +",()->changeLayer(1));
        button(0,3,"Layer "+(layer==Integer.MAX_VALUE?"*":layer),()->{single=!single;if(layer==Integer.MAX_VALUE)changeLayer(0);});
        button(1,3,"+ ▶",()->animate(false));button(2,3,"− ▶",()->animate(true));button(3,3,".patplan ↓",this::export);
        button(0,4,"Reset",()->{layer=Integer.MAX_VALUE;single=mirror=playing=reverse=false;hidden.clear();turns=0;});
        button(1,4,Component.translatable("gui.done").getString(),this::onClose);
        button(2,4,Component.translatable("options.off").getString(),()->{active=null;onClose();});
        button(3,4,"Hide Y",()->{if(layer==Integer.MAX_VALUE)changeLayer(0);for(var c:entry().plan.cells())if(c.point().y()==layer)hidden.add(c.point());});
    }
    private void animate(boolean backwards){started=net.minecraft.Util.getMillis();reverse=backwards;playing=true;}
    private void select(int delta){selected=Math.floorMod(selected+delta,choices.size());hidden.clear();layer=Integer.MAX_VALUE;single=playing=reverse=false;}
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        offset=Math.clamp(offset-(int)Math.signum(dy),0,Math.max(0,materials.size()-4));return true;
    }
    @Override public void renderBackground(GuiGraphics g,int x,int y,float partial){}
    @Override public void render(GuiGraphics g,int x,int y,float partial){
        if(!PatControls.disabled("blur.off"))super.renderBackground(g,x,y,partial);
        else g.fill(0,0,width,height,0x50000000);
        int l=width/2-150,t=height/2-103;
        g.fill(l,t,l+300,t+206,0xf0101d2b);
        Panel.text(g,font,Component.literal(choices.get(selected).toString()),l+7,t+5,285,0xff80fff2);
        Panel.text(g,font,Component.literal(origin.toShortString()+"   •   "+ghosts.size()+"   "+message),l+7,t+16,285,-1);
        for(int i=0;i+offset<materials.size()&&i<4;i++)Panel.text(g,font,Component.literal(materials.get(i+offset)),l+8,t+133+i*12,282,-1);
        Panel.text(g,font,Component.translatable("patgui.stock"),l+7,t+188,285,0xff80fff2);
        super.render(g,x,y,partial);
    }
}
