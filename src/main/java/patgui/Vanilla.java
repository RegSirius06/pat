package patgui;
import pat.PatLayout;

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
    private static boolean skins=!Boolean.getBoolean("patgui.disableSkins");
    @SubscribeEvent public static void key(ScreenEvent.KeyPressed.Post e) {
        if(e.getScreen() instanceof TitleScreen t && e.getKeyCode()==298)
            Minecraft.getInstance().setScreen(new Gallery(t));
    }
    @SubscribeEvent public static void background(ContainerScreenEvent.Render.Background e) {
        if(!skins) return;
        var s=e.getContainerScreen();
        Class<?> type=s.getClass();
        boolean furnace=type==FurnaceScreen.class || type==SmokerScreen.class || type==BlastFurnaceScreen.class;
        boolean crafting=type==CraftingScreen.class, trade=type==MerchantScreen.class;
        if(!furnace && !crafting && !trade) return;
        var g=e.getGuiGraphics();
        int x=s.getGuiLeft(), y=s.getGuiTop();
        int accent=furnace?0xffffa744:trade?0xff94d661:0xff56dad0;
        int result=crafting?0:2;
        int count=crafting?10:3;
        var menu=s.getMenu();
        if(menu.slots.size()!=count+36) return;
        Panel.frame(g,x+1,y+1,s.getXSize()-2,s.getYSize()-2,0xff304254);
        g.fill(x+4,y+2,x+s.getXSize()-4,y+4,accent);
        for(var slot:menu.slots) {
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
    static boolean enabled() { return skins; }
    static void toggle() { skins=!skins; }
}
