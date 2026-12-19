package patgui;

import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Presentation history only. It never grants a server permission or hides data sent by a server. */
@EventBusSubscriber(modid="pat",value=Dist.CLIENT)
public final class Discovery {
    public interface Awards { boolean pat$completed(ResourceLocation key); }
    private static Path file;
    private static final Set<String> seen=new TreeSet<>();
    private static boolean dirty;
    private static Object connection;
    private static boolean enabled;
    private Discovery(){}
    public static void track(){enabled=true;}
    private static void flush(){
        if(!dirty||file==null)return;
        try{
            Files.createDirectories(file.getParent());
            Path tmp=Files.createTempFile(file.getParent(),"discovery-",".tmp");
            Files.write(tmp,seen);
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);
            dirty=false;
        }catch(java.io.IOException e){org.slf4j.LoggerFactory.getLogger("PAT").warn("Cannot persist discoveries",e);}
    }
    private static void observe(Minecraft mc){
        var player=mc.player;
        var current=mc.getConnection();
        if(connection!=current){
            flush();file=null;dirty=false;seen.clear();connection=current;
        }
        if(player==null||current==null)return;
        if(file==null){
            String world=mc.getSingleplayerServer()!=null?
                mc.getSingleplayerServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize().toString():
                mc.getCurrentServer()!=null?mc.getCurrentServer().ip:"local";
            file=mc.gameDirectory.toPath().resolve("config/pat/discovery-"+UUID.nameUUIDFromBytes(
                (world+"/"+player.getUUID()).getBytes(java.nio.charset.StandardCharsets.UTF_8))+".txt");
            if(Files.isRegularFile(file))try(var lines=Files.lines(file)){lines.limit(65536).forEach(seen::add);}
            catch(java.io.IOException ex){org.slf4j.LoggerFactory.getLogger("PAT").warn("Unreadable discovery file",ex);}
        }
        dirty|=seen.add("dimension:"+player.level().dimension().location());
        var inv=player.getInventory();
        for(int i=0;i<inv.getContainerSize();i++){
            var stack=inv.getItem(i);
            if(!stack.isEmpty())dirty|=seen.add("item:"+BuiltInRegistries.ITEM.getKey(stack.getItem()));
        }
        if(dirty&&player.tickCount%40==0)flush();
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();
        if(enabled&&(mc.getConnection()!=connection||mc.player!=null&&mc.player.tickCount%5==0))observe(mc);
    }
    public static boolean matches(String rule){
        var mc=Minecraft.getInstance();
        if(rule.startsWith("advancement:")){
            var id=ResourceLocation.tryParse(rule.substring(12));
            return id!=null&&mc.getConnection()!=null&&mc.getConnection().getAdvancements() instanceof Awards a&&a.pat$completed(id);
        }
        if(rule.startsWith("item:")||rule.startsWith("dimension:")){
            if(!enabled||connection!=mc.getConnection()||file==null){track();observe(mc);}
            return seen.contains(rule);
        }
        return false;
    }
}
