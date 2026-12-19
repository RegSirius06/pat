package patgui;

import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import pat.PatProfile;
import org.lwjgl.glfw.GLFW;

/** Settings are scoped to a local Minecraft profile. JVM options still work for unattended runs. */
@EventBusSubscriber(modid="pat",value=Dist.CLIENT)
public final class PatControls extends Screen {
    private static final Properties prefs=new Properties();
    private static Path file;
    private static UUID user;
    private static int selected;
    private static final Map<String,double[]> filters=new HashMap<>();
    private static Object lastLevel;
    private static long frames,previous;
    private static double frameTime;
    private static String notice="";
    private final Screen parent;
    private final List<String> providers;
    private final boolean ru;
    private int page,offset;
    public PatControls(Screen parent){
        super(Component.literal("PAT"));
        this.parent=parent;
        providers=PatOverlay.names();
        ru=Minecraft.getInstance().getLanguageManager().getSelected().startsWith("ru");
        if(selected>=providers.size())selected=0;
    }
    private String tr(String rus,String en){return ru?rus:en;}
    static boolean flag(String key){return Boolean.parseBoolean(System.getProperty(key,prefs.getProperty(key,"false")));}
    static int value(String key,int fallback){
        try{return Integer.parseInt(System.getProperty(key,prefs.getProperty(key,""+fallback)));}
        catch(NumberFormatException ex){return fallback;}
    }
    public static boolean disabled(String key){return flag("pat."+key);}
    static void frame(){
        long now=System.nanoTime();
        if(previous!=0&&now-previous<1_000_000_000L)frameTime=frameTime==0?(now-previous)/1e6:frameTime*.95+(now-previous)/2e7;
        previous=now;frames++;
    }
    static double smooth(String key,double value){
        double[] state=filters.computeIfAbsent(key,k->new double[]{frames,value});
        if(frames-state[0]>5||flag("pat.motion.off"))state[1]=value;
        else state[1]+=(value-state[1])*.22;
        state[0]=frames;
        return state[1];
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        Minecraft mc=Minecraft.getInstance();
        if(lastLevel!=mc.level){lastLevel=mc.level;filters.clear();previous=frames=0;frameTime=0;}
        UUID uid=mc.getUser().getProfileId();
        if(file!=null&&Objects.equals(uid,user))return;
        user=uid;file=mc.gameDirectory.toPath().resolve("config/pat/preferences-"+uid+".properties");
        prefs.clear();
        if(Files.isRegularFile(file))try(var in=Files.newInputStream(file)){prefs.load(in);}
        catch(Exception ex){prefs.clear();notice="! "+ex.getMessage();}
        PatProfile.quality=PatProfile.Quality.values()[Math.clamp(value("pat.quality",1),0,2)];
        PatProfile.enabled=flag("pat.profile");
        Vanilla.apply(flag("patgui.skins"));
    }
    static void set(String key,Object value){
        prefs.setProperty(key,""+value);
        if(file==null)return;
        try{
            Files.createDirectories(file.getParent());
            Path tmp=Files.createTempFile(file.getParent(),"options-",".tmp");
            try(var out=Files.newOutputStream(tmp)){prefs.store(out,"PAT");}
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);
        }catch(Exception ex){notice="! "+ex.getMessage();}
    }
    @SubscribeEvent public static void key(InputEvent.Key e){
        var mc=Minecraft.getInstance();
        if(e.getKey()==GLFW.GLFW_KEY_F8&&e.getAction()==GLFW.GLFW_PRESS&&mc.screen==null&&mc.player!=null&&Screen.hasControlDown())
            mc.setScreen(new PatControls(null));
    }
    private String base(){return "pat.hud."+user+"."+(providers.isEmpty()?"pat:demo":providers.get(selected))+".";}
    private void button(int x,int y,int w,String text,Runnable action){
        addRenderableWidget(Button.builder(Component.literal(text),b->{action.run();if(minecraft.screen==this)rebuildWidgets();})
                .bounds(width/2+x,height/2+y,w,18).build());
    }
    private void toggle(int x,int y,String key,String title){
        button(x,y,142,title+"  "+(flag(key)?"−":"+"),()->set(key,!flag(key)));
    }
    private void pair(int x,int y,String name,String key,int fallback,int delta,int low,int high){
        int n=value(key,fallback);
        button(x,y,108,name+" "+n+"  −",()->set(key,Math.clamp(n-delta,low,high)));
        button(x+110,y,32,"+",()->set(key,Math.clamp(n+delta,low,high)));
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){
        String k=base();
        button(-145,-86,92,"HUD",()->page=0);
        button(-50,-86,100,tr("Эффекты","Effects"),()->page=1);
        button(53,-86,92,tr("Профиль","Profile"),()->page=2);
        if(page==0){
            button(-145,-63,290,providers.isEmpty()?tr("Образец","Preview"):providers.get(selected)+"   ▶",()->{
                if(!providers.isEmpty())selected=(selected+1)%providers.size();});
            pair(-145,-42,"X",k+"x",0,5,-1000,1000);pair(3,-42,"Y",k+"y",0,5,-1000,1000);
            pair(-145,-21,tr("Масштаб","Scale"),k+"scale",100,10,50,200);
            pair(3,-21,tr("Альфа","Opacity"),k+"alpha",219,16,24,255);
            toggle(-145,0,k+"hidden",tr("Видимость","Visible"));
            toggle(3,0,k+"compact",tr("Полный вид","Full size"));
            button(-145,75,142,tr("Сбросить","Reset"),()->{for(String p:List.of("x","y","scale","alpha","hidden","compact"))prefs.remove(k+p);set(k+"x",0);});
        }else if(page==1){
            toggle(-145,-60,"pat.effects.off",tr("Экранные эффекты","Screen effects"));
            toggle(3,-60,"pat.effects.noFlash",tr("Вспышки","Flashes"));
            toggle(-145,-38,"pat.sound.off",tr("Звук PAT","PAT sound"));
            toggle(3,-38,"pat.particles.off",tr("Частицы","Particles"));
            toggle(-145,-16,"pat.shake.off",tr("Тряска","Shake"));
            toggle(3,-16,"pat.blur.off",tr("Размытие","Blur"));
            toggle(-145,6,"pat.motion.off",tr("Сглаживание","Smoothing"));
            toggle(3,6,"pat.flows.off",tr("Потоки","Flows"));
            button(-145,28,142,"Minecraft  "+(Vanilla.enabled()?"+":"−"),Vanilla::toggle);
            button(3,28,142,tr("Качество","Quality")+"  "+PatProfile.quality,()->{
                int q=(PatProfile.quality.ordinal()+1)%3;PatProfile.quality=PatProfile.Quality.values()[q];set("pat.quality",q);});
            toggle(3,50,"pat.lens.off",tr("Искажение","Distortion"));
            button(-145,50,142,Vanilla.screenName()+"   "+(flag("patgui.exclude."+Vanilla.screenName())?"−":"+"),()->{
                String key="patgui.exclude."+Vanilla.screenName();set(key,!flag(key));});
            button(-145,75,142,tr("Следующее окно","Next screen"),Vanilla::nextScreen);
        }else{
            button(-145,-60,142,"CPU  "+(PatProfile.enabled?"+":"−"),()->{PatProfile.enabled=!PatProfile.enabled;set("pat.profile",PatProfile.enabled);});
            button(3,-60,142,tr("Очистить","Clear"),()->{PatProfile.reset();offset=0;});
            button(-145,75,142,"CSV",()->{
                try{Path target=file.getParent().resolve("profile-"+System.currentTimeMillis()+".csv");
                    Files.createDirectories(target.getParent());PatProfile.export(target);notice=target.getFileName().toString();}
                catch(Exception ex){notice="! "+ex.getMessage();}
            });
        }
        button(3,75,142,Component.translatable("gui.done").getString(),this::onClose);
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        offset=Math.clamp(offset-(int)Math.signum(dy),0,Math.max(0,PatProfile.snapshot().size()-7));return true;
    }
    @Override public void renderBackground(GuiGraphics g,int x,int y,float partial){}
    @Override public void render(GuiGraphics g,int x,int y,float partial){
        if(!PatControls.disabled("blur.off"))super.renderBackground(g,x,y,partial);
        else g.fill(0,0,width,height,0x50000000);
        int l=width/2-151,t=height/2-108;
        g.fill(l,t,l+302,t+216,0xf9122230);Panel.frame(g,l,t,302,216,0xff519a97);
        Panel.text(g,font,Component.literal("PAT   /   "+tr("Настройки","Settings")+"   "+notice),l+7,t+7,287,0xff86eed7);
        if(page==0){
            int i=0;
            for(var style:PatOverlay.Meter.values()){
                PatOverlay.gauge(g,l+11+i*35,t+133,30,39,0xff67e8d1,.66,style);
                i++;
            }
        }
        if(page==2){
            String usage=String.format(Locale.ROOT,"%.1f ms    JVM %d MiB",frameTime,PatProfile.heap()/1048576);
            g.drawString(font,usage,l+8,t+72,0xffa4efcf,false);
            g.drawString(font,"CPU µs    #    quads    draws    resource",l+8,t+85,0xff86bccc,false);
            int i=0;
            for(var e:PatProfile.snapshot().entrySet().stream().sorted(Comparator.comparingLong(a->-a.getValue().nanos())).skip(offset).limit(7).toList()){
                var c=e.getValue();long n=Math.max(1,c.samples());
                String label=String.format(Locale.ROOT,"%6.1f  %d  %d  %d   %s",c.nanos()/1000d/n,c.instances(),c.quads()/n,c.submissions()/n,e.getKey());
                Panel.text(g,font,Component.literal(label),l+8,t+98+11*i++,284,-1);
            }
        }
        super.render(g,x,y,partial);
    }
}
