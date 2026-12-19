package orchard;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;
import pat.*;
import pat.neoforge.*;
import patgui.*;
import patgui.PatOverlay.*;
import java.util.*;

/** Optional client demonstration. Pass an anchor in your test world and call close on disconnect. */
public final class OrchardClient implements Provider,AutoCloseable {
    private static final ResourceLocation ID=ResourceLocation.parse("orchard:stall");
    private final BlockPos anchor;
    private final List<Flow> paths=new ArrayList<>();
    private final Display display;
    public OrchardClient(BlockPos origin){
        anchor=origin;
        var centre=origin.getCenter();
        String[] channels={"power","steam","pollen","signal","heat","water","drive","fruit","sap"};
        int[] colors={0xffffca45,0xff89ffff,0xff8aff75,0xffff4068,0xfff57328,0xff328cff,0xffbb9fff,0xff82dd72,0xaa00dfb8};
        for(int i=0;i<channels.length;i++){
            int side=i%3-1,row=i/3;
            var a=centre.add(side*1.6,row*1.2-1,-1.5);
            var b=a.add(.87,0,0);
            paths.add(new Flow("orchard:"+channels[i],List.of(a,b,b.add(0,.68,0),b.add(0,.68,.45)),.2+.08*i,colors[i],
                i==7?new ItemStack(Items.APPLE):ItemStack.EMPTY,PatRoute.Style.values()[i],0xfffcf8df,
                i==8?ResourceLocation.parse("minecraft:textures/block/oak_planks.png"):null));
        }
        var face=PatSurface.face(PatTransform.Direction.NORTH,128,List.of(
            new PatSurface.Control("stock",2,4,124,30,true),
            new PatSurface.Control("lever",2,37,124,28,true),
            new PatSurface.Control("power",2,68,124,44,false)));
        display=new Display(origin,face,Map.of("stock",Component.literal("Fruit"),"lever",Component.literal("Gate"),"power",Component.literal("Stock")),
            Map.of("stock",.75),Map.of("power",new double[]{.3,.4,.7,.6,.8,.65,.95}),
            Map.of("stock",new Decoration(new ItemStack(Items.APPLE),null,Switch.TOGGLE,true),
                "lever",new Decoration(ItemStack.EMPTY,ResourceLocation.parse("minecraft:textures/item/stick.png"),Switch.LEVER,false)));
        PatOverlay.put(ID,this);
    }
    public Iterable<Flow> flows(LocalPlayer p){return paths;}
    public Iterable<Display> displays(LocalPlayer p){return List.of(display);}
    public Iterable<PatPacking.Rect> reserved(LocalPlayer p){return List.of(new PatPacking.Rect(0,0,130,30));}
    public ItemStack icon(LocalPlayer p,int index){return new ItemStack(Items.APPLE);}
    public List<Hud> instruments(LocalPlayer p){
        if(p.blockPosition().distSqr(anchor)>4096)return List.of();
        return List.of(new Hud(Anchor.TOP_LEFT,Component.literal("Stock  12/16"),.75,0xff66ffbb,new double[]{.1,.4,.2,.3,.75}),
            new Hud(Anchor.TOP_LEFT,Component.literal("Day "+p.level().getDayTime()/24000),Math.floorMod(p.level().getDayTime(),24000L)/24000d,0xffffae56,null,Meter.RING));
    }
    /** Call once during client registration with a dimension and a cart owned by this mod. */
    public static void register(ResourceLocation dimension,net.minecraft.world.entity.EntityType<?> cart){
        var profile=ResourceLocation.parse("orchard:ambience.json");
        PatSky.register(dimension,PatAmbience.sky(profile,(world,partial)->world.getDayTime()+partial));
        PatWeather.register(dimension,(w,eye,biome)->new PatWeather.Climate(0xffe6bf,0x68ffd1,
                .45f,.2f,1,w.getRainLevel(1),eye.getY()<70?.15f:.03f));
        PatVehicle.register(ID,e->e.getType()==cart?new PatVehicle.Mount(
                new PatVehicle.Camera(.1f,.2f,0,0),new PatVehicle.Camera(0,.35f,0,1.9f)):null);
        PatVehicle.registerPose(ID,e->e.getVehicle()!=null&&e.getVehicle().getType()==cart?
                new PatVehicle.Pose(0,0,0,0,0,-40,-76,Set.of()):null);
        Projection.register(ID,PatBlueprint.parse("patplan 1\n0 0 0 ! minecraft:barrel minecraft:chest\n1 0 0 ! minecraft:oak_planks\n"));
        PatAudio.register(ID,()->{
            var p=net.minecraft.client.Minecraft.getInstance().player;
            if(p==null||p.getVehicle()==null||p.getVehicle().getType()!=cart)return List.of();
            var vehicle=p.getVehicle();
            return List.of(new PatAudio.Track(vehicle.getUUID(),ID,net.minecraft.sounds.SoundEvents.MINECART_RIDING,
                    vehicle.position(),.2f,.6f+(float)Math.min(1,vehicle.getDeltaMovement().length()),true));
        });
    }
    public static PatVisual animate(double distance,double opening,double steering,double rain){
        return new PatDynamics.Drive(distance,.25,opening,0,1,steering).apply(new PatVisual())
                .finish("deck",new PatFinish(1,1,0,.4,.1,List.of(new PatFinish.Layer(PatFinish.Weather.WATER,rain))));
    }
    public static Manual book(){
        var guide=new Manual(ResourceLocation.parse("orchard:guide.json"),"Orchard",rule->false);
        var press=new PatProcess("orchard:pack","minecraft:barrel",0,List.of(
            PatProcess.Slot.item(PatProcess.Role.INPUT,"minecraft:apple*3","orchard"),
            PatProcess.Slot.item(PatProcess.Role.OUTPUT,"minecraft:golden_apple","orchard")),
            Map.of("duration","40 t"),Set.of(PatProcess.Channel.BOOK,PatProcess.Channel.SCENE));
        guide.process(press);
        guide.bind("minecraft:apple","orchard:market");
        return guide.demonstrate("orchard:pack",press).theme("orchard:market",PatTheme.CRYSTAL);
    }
    public void close(){PatOverlay.remove(ID);}
}
