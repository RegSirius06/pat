package patgui;
import net.minecraft.world.item.MapItem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.*;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

@EventBusSubscriber(modid="pat",value=Dist.CLIENT)
public final class Vanilla {
    private static boolean skins=Boolean.getBoolean("patgui.skins");
    private static final java.util.Set<Class<?>> screens=new java.util.HashSet<>(java.util.List.of(
        InventoryScreen.class,CreativeModeInventoryScreen.class,CraftingScreen.class,MerchantScreen.class,
        FurnaceScreen.class,SmokerScreen.class,BlastFurnaceScreen.class,ContainerScreen.class,HopperScreen.class,
        AnvilScreen.class,EnchantmentScreen.class,BrewingStandScreen.class,BeaconScreen.class,SmithingScreen.class,
        CartographyTableScreen.class,net.minecraft.client.gui.screens.recipebook.RecipeBookComponent.class,MapItem.class,net.minecraft.client.gui.screens.advancements.AdvancementsScreen.class));
    public static void style(Class<?> screen,boolean active){
        if(active)screens.add(screen);else screens.remove(screen);
    }
    private static boolean styled(Class<?> type){
        return enabled()&&screens.contains(type)&&!PatControls.flag("patgui.exclude."+type.getSimpleName());
    }
    private static final java.util.Map<net.minecraft.resources.ResourceLocation,java.util.function.Consumer<String>> manuals=new java.util.LinkedHashMap<>();
    public static void manual(net.minecraft.resources.ResourceLocation id,java.util.function.Consumer<String> inspect){
        if(manuals.putIfAbsent(id,inspect)!=null)throw new IllegalArgumentException("Duplicate manual "+id);
    }
    @SubscribeEvent public static void border(ScreenEvent.Render.Post e){
        if(!enabled())return;
        if(e.getScreen() instanceof net.minecraft.client.gui.screens.recipebook.RecipeUpdateListener host){
            var book=host.getRecipeBookComponent();
            var screen=e.getScreen();
            if(book!=null&&book.isVisible()&&styled(net.minecraft.client.gui.screens.recipebook.RecipeBookComponent.class))
                Panel.frame(e.getGuiGraphics(),(screen.width-147)/2-(screen.width<379?0:86),(screen.height-166)/2,147,166,0xff56dad0);
        }
        if(e.getScreen() instanceof net.minecraft.client.gui.screens.advancements.AdvancementsScreen s&&styled(s.getClass()))
            Panel.frame(e.getGuiGraphics(),(s.width-252)/2,(s.height-140)/2,252,140,0xff56dad0);
    }
    @SubscribeEvent public static void key(ScreenEvent.KeyPressed.Post e) {
        if(e.getKeyCode()==73 && net.minecraft.client.gui.screens.Screen.hasControlDown()
                && e.getScreen() instanceof AbstractContainerScreen<?> s && s.getSlotUnderMouse()!=null){
            var stack=s.getSlotUnderMouse().getItem();
            if(!stack.isEmpty()){
                var key=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
                for(var entry:manuals.entrySet())if(entry.getKey().getNamespace().equals(key.getNamespace())){
                    entry.getValue().accept(key.toString());return;
                }
            }
        }
        if(e.getScreen() instanceof TitleScreen t && e.getKeyCode()==org.lwjgl.glfw.GLFW.GLFW_KEY_F8)
            Minecraft.getInstance().setScreen(net.minecraft.client.gui.screens.Screen.hasControlDown()?new PatControls(t):new Gallery(t));
    }
    @SubscribeEvent public static void background(ContainerScreenEvent.Render.Background e) {
        if(!skins) return;
        var s=e.getContainerScreen();
        Class<?> type=s.getClass();
        boolean furnace=type==FurnaceScreen.class || type==SmokerScreen.class || type==BlastFurnaceScreen.class;
        boolean crafting=type==CraftingScreen.class, trade=type==MerchantScreen.class;
        if(!styled(type))return;
        var g=e.getGuiGraphics();
        int x=s.getGuiLeft(), y=s.getGuiTop();
        int accent=furnace?0xffffa744:trade?0xff94d661:0xff56dad0;
        int result=crafting?0:2;
        int count=crafting?10:3;
        var menu=s.getMenu();
        boolean classic=(crafting||furnace||trade)&&menu.slots.size()==count+36;
        Panel.frame(g,x+1,y+1,s.getXSize()-2,s.getYSize()-2,0xff304254);
        g.fill(x+4,y+2,x+s.getXSize()-4,y+4,accent);
        for(var slot:menu.slots) {
            if(!slot.isActive()||slot.x<0||slot.y<0||slot.x+16>s.getXSize()||slot.y+16>s.getYSize())continue;
            if(!classic){Panel.frame(g,x+slot.x-1,y+slot.y-1,18,18,0x96607285);continue;}
            int rim=slot.index==result?0xffffcc65:slot.index>=count?0xff607285:
                furnace && slot.index==1?0xffff7850:accent;
            Panel.slot(g,x+slot.x-1,y+slot.y-1,rim);
        }
        if(menu instanceof AbstractFurnaceMenu m) {
            Panel.meter(g,x+78,y+52,28,6,accent,m.getBurnProgress(),false);
            Panel.meter(g,x+46,y+18,7,49,0xffff7650,m.isLit()?m.getLitProgress():0,true);
        } else if(menu instanceof MerchantMenu m) {
            int total=m.getOffers().size(), active=0;
            for(var offer:m.getOffers()) if(!offer.isOutOfStock()) active++;
            if(total>0) Panel.meter(g,x+108,y+64,160,6,accent,(double)active/total,false);
        }
    }
    public static void mapBorder(com.mojang.blaze3d.vertex.PoseStack pose,net.minecraft.client.renderer.MultiBufferSource buffers){
        if(!styled(MapItem.class))return;
        var v=buffers.getBuffer(net.minecraft.client.renderer.RenderType.gui());
        var m=pose.last().pose();
        for(int[] edge:new int[][]{{-1,-1,129,0},{-1,128,129,129},{-1,0,0,128},{128,0,129,128}}){
            for(int i:new int[]{0,2,3,1})v.addVertex(m,edge[(i&1)*2],edge[1+(i>>1)*2],-.04f).setColor(0xff47cfbd);
        }
    }
    public static boolean enabled() { return skins&&!Boolean.getBoolean("patgui.disableSkins"); }
    static void toggle() { skins=!skins;PatControls.set("patgui.skins",skins); }
    static void apply(boolean enabled){skins=enabled;}
    private static int index;
    static String screenName(){
        var names=screens.stream().map(Class::getSimpleName).sorted().toList();
        return names.isEmpty()?"–":names.get(index%names.size());
    }
    static void nextScreen(){index++;}
}
