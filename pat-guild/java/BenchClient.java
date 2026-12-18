package patguild;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import patgui.*;

@EventBusSubscriber(modid="patguild",value=Dist.CLIENT)
public final class BenchClient {
    @SubscribeEvent public static void register(RegisterMenuScreensEvent e) {
        e.<Bench.Sort,PatScreen<Bench.Sort>>register(Bench.TYPE.get(),(m,inv,title)->new PatScreen<>(m,inv,title,Bench.Sort.UI,new Panel.Data() {
            public double value(String key) {
                if(key.equals("progress")) return m.getSlot(4).hasItem()?1:0;
                double total=0;
                for(int i=0;i<4;i++) {
                    var s=m.getSlot(i).getItem();
                    if(!s.isEmpty()) total+=key.equals("fluid")?1:s.getCount()/(double)s.getMaxStackSize();
                }
                return total/4;
            }
            public double[] series(String key) { return GuildClient.samples(); }
            public Component text(String key) { return Component.translatable("patguild."+key); }
            public boolean enabled(String key) { return value("fluid")>0 && !m.getSlot(4).hasItem(); }
            public void press(String key) {
                var mc=Minecraft.getInstance();
                if(mc.gameMode!=null && mc.player!=null && mc.player.containerMenu==m)
                    mc.gameMode.handleInventoryButtonClick(m.containerId,0);
            }
        }));
    }
}
