package patgui;

import java.util.*;
import java.nio.file.*;
import java.io.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.Util;
import pat.PatProcess;
import pat.PatTimeline;
import static patgui.Manual.tr;

final class ManualScreen extends Screen {
    record Hit(int x,int y,int w,int h,Runnable action) {
        boolean contains(double u,double v){return u>=x&&u<x+w&&v>=y&&v<y+h;}
    }
    record Mark(String id,int variant,int offset,int scroll,String query,String mode) {}
    private final Screen parent;
    final Manual book;
    private final List<Hit> hits=new ArrayList<>();
    private final Deque<Mark> back=new ArrayDeque<>();
    private final Set<String> stars=new LinkedHashSet<>(),folds=new HashSet<>();
    private final Map<String,SceneView> views=new HashMap<>();
    private final Path file;
    private String current,mode="",query="";
    private List<String> list=List.of();
    private int variant,offset,scroll,maxScroll,left,top,mx,my;
    private EditBox search;
    private ItemStack tip;
    private Component detail;
    private int PAPER,INK,TEAL,DARK,LIME,GOLD;
    private PatTheme theme;
    private boolean contrast,articleClip,spread;
    private int zoom=100,column,secondScroll,secondMax;
    private float scale=1;
    private String facing="";
    private void measure(){
        int widthNeeded=spread?511:312;
        scale=Math.min(zoom/100f,Math.min((width-4f)/widthNeeded,(height-4f)/220));
        left=Math.round((width-widthNeeded*scale)*.5f);
        top=Math.round((height-220*scale)*.5f);
    }
    private int localX(double x){return (int)Math.floor((x-left)/scale);}
    private int localY(double y){return (int)Math.floor((y-top)/scale);}
    private void layout(){measure();search.setPosition(7,25);hits.clear();}
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(hasControlDown()){
            if(key==68){spread=!spread;layout();return true;}
            if(key==61||key==45||key==48||key==334||key==333){
                zoom=key==48?100:Math.clamp(zoom+(key==61||key==334?10:-10),70,200);
                layout();return true;
            }
        }
        if(!search.isFocused()){
            if(key==266||key==267){scroll=Math.clamp(scroll+(key==267?150:-150),0,maxScroll);return true;}
            if(key==259){previous();return true;}
            if(key==262||key==263){
                var ids=List.copyOf(book.pages.keySet());
                if(ids.contains(current))go(ids.get(Math.floorMod(ids.indexOf(current)+(key==262?1:-1),ids.size())));
                return true;
            }
        }
        return super.keyPressed(key,scan,mods);
    }
    private void palette(){
        theme=book.pagesTheme.getOrDefault(current,book.theme);
        if(contrast)theme=theme.contrast();
        PAPER=theme.color("paper",-1);INK=theme.color("ink",0xff172d34);TEAL=theme.color("accent",0xff116962);
        DARK=theme.color("panel",0xff102630);LIME=theme.color("highlight",0xff83e4c5);GOLD=theme.color("selection",0xffffc360);
    }
    ManualScreen(Screen parent,Manual book,String target) {
        super(Component.literal(book.title));
        this.parent=parent;this.book=book;
        var mc=Minecraft.getInstance();
        file=mc.gameDirectory.toPath().resolve("config/pat/manual-"+mc.getUser().getProfileId()+"-"+book.source.toString().replaceAll("[^a-z0-9._-]","_")+".properties");
        var p=new Properties();
        if(Files.isRegularFile(file))try(var in=Files.newInputStream(file)){p.load(in);}
        catch(IOException|IllegalArgumentException ex){p.clear();}
        spread=Boolean.parseBoolean(p.getProperty("spread","false"));
        zoom=p.containsKey("zoom")?Math.max(70,number(p,"zoom",200)):100;
        contrast=Boolean.parseBoolean(p.getProperty("contrast","false"));
        for(String id:p.getProperty("stars","").split(","))if(book.index.containsKey(id))stars.add(id);
        if("!catalog".equals(target)){mode="catalog";target=book.recipes.keySet().stream().findFirst().orElse(null);}
        current=target==null?p.getProperty("last"):target;
        if(current!=null&&!book.index.containsKey(current)&&book.uses.containsKey(current)){
            mode=current;current=book.uses.get(mode).getFirst();
        }
        if(!book.index.containsKey(current))current=home();
        if(target==null){
            query=p.getProperty("query","");
            mode=validMode(p.getProperty("mode",""));
            for(int i=0;i<80;i++){
                String key="history."+i+".";
                String id=p.getProperty(key+"id");
                if(id==null)break;
                if(!book.index.containsKey(id))continue;
                int count=book.recipes.getOrDefault(id,List.of()).size();
                back.addLast(new Mark(id,number(p,key+"variant",Math.max(0,count-1)),
                        number(p,key+"offset",book.index.size()),number(p,key+"scroll",100000),
                        p.getProperty(key+"query",""),validMode(p.getProperty(key+"mode",""))));
            }
            try{
                variant=Math.clamp(Integer.parseInt(p.getProperty("variant","0")),0,Math.max(0,book.recipes.getOrDefault(current,List.of()).size()-1));
                scroll=Math.clamp(Integer.parseInt(p.getProperty("scroll","0")),0,100000);
            }catch(NumberFormatException ignored){}
        }
    }
    private String validMode(String mode){
        return mode.equals("catalog")||mode.equals("stars")||book.uses.containsKey(mode)?mode:"";
    }
    private static int number(Properties p,String key,int max){
        try{return Math.clamp(Integer.parseInt(p.getProperty(key,"0")),0,max);}
        catch(NumberFormatException ignored){return 0;}
    }
    @Override public void removed(){
        var p=new Properties();
        int i=0;
        for(var mark:back){
            String key="history."+(i++)+".";
            p.setProperty(key+"id",mark.id);
            p.setProperty(key+"variant",""+mark.variant);
            p.setProperty(key+"offset",""+mark.offset);
            p.setProperty(key+"scroll",""+mark.scroll);
            p.setProperty(key+"query",mark.query);
            p.setProperty(key+"mode",mark.mode);
        }
        p.setProperty("spread",""+spread);p.setProperty("zoom",""+zoom);
        p.setProperty("mode",mode);
        p.setProperty("contrast",""+contrast);
        p.setProperty("stars",String.join(",",stars));p.setProperty("last",current);p.setProperty("query",query);
        p.setProperty("variant",""+variant);p.setProperty("scroll",""+scroll);
        try{
            Files.createDirectories(file.getParent());
            try(var out=Files.newOutputStream(file)){p.store(out,"PAT");}
        }catch(IOException ex){org.slf4j.LoggerFactory.getLogger("PAT").warn("Cannot save {}",file,ex);}
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override public boolean isPauseScreen(){return false;}
    String home(){return book.pages.keySet().iterator().next();}
    @Override protected void init(){
        measure();
        search=addRenderableWidget(new EditBox(font,7,25,100,15,Component.translatable("gui.recipebook.search_hint")));
        search.setMaxLength(160);search.setHint(Component.translatable("gui.recipebook.search_hint"));
        search.setValue(query);
        search.setResponder(s->{query=s;mode="";filter();});
        filter(); reveal();
    }
    void filter(){
        String term=query.strip().toLowerCase(Locale.ROOT);
        var source=switch(mode){
            case "stars"->new ArrayList<>(stars);
            case "catalog"->new ArrayList<>(book.recipes.keySet());
            case ""->new ArrayList<>(book.index.keySet());
            default->new ArrayList<>(book.uses.getOrDefault(mode,List.of()));
        };
        source.removeIf(k->!book.index.get(k).contains(term));
        source.sort(Comparator.comparingInt(k->book.pages.containsKey(k)?0:1));
        list=source;offset=0;
    }
    void reveal(){int n=list.indexOf(current);if(n>=0&&(n<offset||n>=offset+11))offset=Math.min(n,Math.max(0,list.size()-11));}
    void save(){
        if(back.size()>=80)back.removeLast();
        back.push(new Mark(current,variant,offset,scroll,query,mode));
    }
    void go(String k){
        if(!book.index.containsKey(k)||current.equals(k))return;
        save();current=k;variant=scroll=0;reveal();
    }
    void show(String kind){
        save();search.setValue("");mode=kind;filter();
        if(!list.isEmpty()){current=list.getFirst();variant=scroll=0;}
    }
    void previous(){
        if(back.isEmpty()){show("");back.clear();return;}
        var p=back.pop();current=p.id;variant=p.variant;scroll=p.scroll;search.setValue(p.query);
        mode=p.mode;filter();offset=Math.min(p.offset,Math.max(0,list.size()-11));
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        int n=(int)Math.signum(dy);
        if(hasControlDown()){zoom=Math.clamp(zoom+10*n,70,200);layout();return true;}
        if(spread&&localX(x)>=312)secondScroll=Math.clamp(secondScroll-22*n,0,secondMax);
        else if(localX(x)<114)offset=Math.clamp(offset-3*n,0,Math.max(0,list.size()-11));
        else scroll=Math.clamp(scroll-22*n,0,maxScroll);
        return true;
    }
    @Override public boolean mouseClicked(double x,double y,int b){
        if(b==1){previous();return true;}
        if(b==0)for(var h:hits.reversed())if(h.contains(localX(x),localY(y))){
            setFocused(null);h.action.run();hits.clear();return true;
        }
        return super.mouseClicked(localX(x),localY(y),b);
    }
    @Override public boolean mouseDragged(double x,double y,int b,double dx,double dy){
        return super.mouseDragged(localX(x),localY(y),b,dx/scale,dy/scale);
    }
    @Override public boolean mouseReleased(double x,double y,int b){
        return super.mouseReleased(localX(x),localY(y),b);
    }
    void text(GuiGraphics g,String s,int x,int y,int w,int color){
        Panel.text(g,font,theme.apply(Component.literal(s)),x,y,w,color);
    }
    void button(GuiGraphics g,int x,int y,int w,String s,Runnable run){
        var h=new Hit(x+column,y,w,14,run);
        if(!articleClip||y>=7&&y+14<=188)hits.add(h);
        boolean over=h.contains(mx,my);
        g.fill(x,y,x+w,y+14,over?GOLD:TEAL);
        text(g,s,x+Math.max(2,(w-font.width(s))/2),y+3,w-3,over?INK:-1);
    }
    int wrap(GuiGraphics g,String str,int y,int color){
        for(var line:font.split(theme.apply(Component.literal(tr(str))),178)){
            if(y>=-5&&y<190)g.drawString(font,line,123,y,color,false);
            y+=11;
        }
        return y+3;
    }
    void icon(GuiGraphics g,PatProcess.Slot s,int x,int y){
        if(y< -14||y>=188)return;
        Panel.slot(g,x,y,0xffac9068);
        String id=s.alternative(Util.getMillis());
        if(id.equals("-"))return;
        if(s.medium()!=PatProcess.Medium.ITEM){
            var key=net.minecraft.resources.ResourceLocation.tryParse(id.startsWith("#")?id.substring(1):id);
            ItemStack example=ItemStack.EMPTY;
            if(key!=null&&s.medium()==PatProcess.Medium.FLUID){
                var fluid=net.minecraft.core.registries.BuiltInRegistries.FLUID.get(key);
                if(fluid!=null&&fluid.getBucket()!=null)example=new ItemStack(fluid.getBucket());
            }else if(key!=null){
                var tag=net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,key);
                var choices=net.minecraft.core.registries.BuiltInRegistries.ITEM.getTag(tag).orElse(null);
                if(choices!=null&&choices.size()>0)example=new ItemStack(choices.get(Math.floorMod(Util.getMillis()/1750,choices.size())).value());
            }
            if(!example.isEmpty())g.renderItem(example,x+1,y+1);
            text(g,s.medium()==PatProcess.Medium.FLUID?"≈":"#",x+1,y+1,12,INK);
            if(mx>=x+column&&mx<x+column+18&&my>=y&&my<y+18&&my>=7&&my<188)
                detail=Component.literal(id+" × "+s.amount());
            return;
        }
        ItemStack stack=book.item(id,s.amount());
        Hit h=new Hit(x+column,y,18,18,()->{if(hasShiftDown())show(id);else if(book.recipes.containsKey(id))go(id);else if(book.articles.containsKey(id))go(book.articles.get(id));else show(id);});
        if(y>=7&&y+18<=188)hits.add(h);
        if(h.contains(mx,my)&&my>=7&&my<188){tip=stack;Panel.frame(g,x,y,18,18,GOLD);}
        g.renderItem(stack,x+1,y+1);g.renderItemDecorations(font,stack,x+1,y+1);
    }
    int icons(GuiGraphics g,List<String> items,List<String> labels,int y){
        int cols=labels==null?8:3;
        for(int i=0;i<items.size();i++){
            int r=i/cols;
            icon(g,PatProcess.Slot.item(PatProcess.Role.INPUT,items.get(i),book.namespace),123+i%cols*22,y+r*22);
            if(labels!=null&&i%cols==0&&r<labels.size())text(g,tr(labels.get(r)),196,y+r*22+5,104,TEAL);
        }
        return y+22*((items.size()+cols-1)/cols);
    }
    int recipe(GuiGraphics g,String id,int y){
        var all=book.recipes.get(id);
        if(all==null)return y;
        var p=all.get(Math.floorMod(variant,all.size()));
        y=wrap(g,book.label(id)+"  "+(variant%all.size()+1)+"/"+all.size(),y,TEAL);
        if(p.station().contains(":")){
            icon(g,PatProcess.Slot.item(PatProcess.Role.CATALYST,p.station(),book.namespace),123,y);
            text(g,book.label(p.station()),146,y+5,153,INK);y+=22;
        }else y=wrap(g,p.station(),y,INK);
        int duration=0;
        try{duration=Integer.parseInt(p.metrics().getOrDefault("t","0"));}catch(NumberFormatException ignored){}
        if(duration>0){
            long period=50L*duration;
            Panel.meter(g,123,y,173,6,TEAL,(Util.getMillis()%period)/(double)period,false);
            y+=9;
        }
        int n=0,m=0,cols=Math.clamp(p.columns()==0?4:p.columns(),1,4);
        for(var s:p.slots()){
            boolean out=s.role()==PatProcess.Role.OUTPUT||s.role()==PatProcess.Role.BYPRODUCT;
            int i=out?m++:n++;
            icon(g,s,(out?230:123)+i%(out?3:cols)*21,y+i/(out?3:cols)*21);
        }
        text(g,"→",211,y+5,17,TEAL);
        y+=21*Math.max((m+2)/3,(n+cols-1)/cols);
        for(var slot:p.slots()){
            if(slot.probability()!=1||slot.wear()>0){
                String name=slot.medium()==PatProcess.Medium.ITEM?book.label(slot.options().getFirst()):slot.options().getFirst();
                y=wrap(g,name+(slot.probability()!=1?"  "+Math.round(100*slot.probability())+"%":"")+(slot.wear()>0?"  −"+slot.wear():""),y,TEAL);
            }
        }
        for(var e:p.metrics().entrySet())y=wrap(g,(e.getKey().equals("info")?"":e.getKey()+" ")+e.getValue(),y,INK);
        return y;
    }
    int chapters(GuiGraphics g,String parent,int depth,int y){
        for(var entry:book.pages.entrySet()){
            String key=entry.getKey();
            if(!Objects.equals(book.parents.get(key),parent))continue;
            String name=entry.getValue().chapter();
            if(name==null&&parent==null&&!book.parents.containsValue(key))continue;
            int indent=Math.min(depth,8)*8;
            button(g,123+indent,y,178-indent,tr(name==null?entry.getValue().title():name),()->go(key));
            y=chapters(g,key,depth+1,y+16);
        }
        return y;
    }
    int article(GuiGraphics g,Manual.Page page,int y){
        if(page.chapter()!=null)y=wrap(g,page.chapter(),y,TEAL);
        y=wrap(g,page.title(),y,INK);
        if("contents".equals(page.kind()))y=chapters(g,null,0,y);
        y=icons(g,List.of(page.items()),book.diagrams.get(page.kind()),y);
        if(!page.body().isEmpty())y=wrap(g,page.body(),y,INK);
        int skip=0,partIndex=0;
        for(var part:page.parts()){
            String t=tr(part.text()),target=book.id(part.target());
            partIndex++;
            if(part.type().equals("end")){if(skip>0)skip--;continue;}
            if(skip>0){if(part.type().equals("fold"))skip++;continue;}
            switch(part.type()){
                case "heading","warning","text"->y=wrap(g,t,y,part.type().equals("heading")?TEAL:part.type().equals("warning")?theme.color("warning",0xffa43612):INK);
                case "link"->{if(book.index.containsKey(target)){button(g,123,y,178,t,()->go(target));y+=16;}}
                case "items","materials"->y=icons(g,part.items(),null,y);
                case "table"->{for(var row:part.items()){var cells=row.split("\\|");for(int i=0;i<cells.length;i++)text(g,tr(cells[i]),123+178*i/cells.length,y,178/cells.length-2,INK);y+=12;}}
                case "image"->{int h=Math.clamp((int)part.value(),12,160);Panel.image(g,target,123,y,178,h);y+=h+4;}
                case "progress"->{y=wrap(g,t,y,TEAL);Panel.meter(g,123,y,178,9,TEAL,book.values.getOrDefault(target,part.value()),false);y+=13;}
                case "recipe"->y=recipe(g,target,y);
                case "fold"->{String key=current+"/"+partIndex;boolean folded=folds.contains(key);if(folded)skip=1;button(g,123,y,178,(folded?"+ ":"− ")+t,()->{if(!folds.add(key))folds.remove(key);});y+=16;}
                case "scene"->{
                    if(y<188&&y+131>7){
                        var timeline=book.scene(target);
                        if(timeline!=null)views.compute(current+"#"+partIndex,(k,view)->view!=null&&view.scene==timeline?view:new SceneView(timeline)).draw(this,g,y);
                        else text(g,book.failed(target)?"! "+target:"…",124,y+16,175,TEAL);
                    }
                    y+=136;
                }
            }
        }
        return y;
    }
    void scrub(int y,java.util.function.DoubleConsumer seek){
        if(y<7||y+6>188)return;
        int x=column+123;
        hits.add(new Hit(x,y,178,6,()->seek.accept(Math.clamp((mx-x)/177d,0d,1d))));
    }
    void selectScene(String key){if(book.recipes.containsKey(key))go(key);else if(book.articles.containsKey(key))go(book.articles.get(key));}
    void clip(GuiGraphics g,int x,int y,int r,int b){g.enableScissor(left+Math.round((column+x)*scale),top+Math.round(y*scale),left+Math.round((column+r)*scale),top+Math.round(b*scale));}
    void sceneHit(int x,int y,int origin,String key){if(y>=Math.max(7,origin)&&y+18<=Math.min(188,origin+94)&&x>=123&&x+18<=301)hits.add(new Hit(x+column,y,18,18,()->selectScene(key)));}
    @Override public void render(GuiGraphics g,int x,int y,float partial){
        renderBackground(g,x,y,partial);
        palette();hits.clear();tip=null;detail=null;mx=localX(x);my=localY(y);
        g.pose().pushPose();g.pose().translate(left,top,0);g.pose().scale(scale,scale,1);
        g.fill(0,0,312,220,DARK);g.fill(114,3,309,217,PAPER);
        if(theme.background()!=null&&!contrast)Panel.image(g,theme.background().toString(),114,3,195,214);
        text(g,book.title,7,10,64,GOLD);button(g,73,6,17,"⌂",()->show(""));
        button(g,92,6,17,spread?"1":"2",()->{spread=!spread;layout();});
        for(int i=0;i<11&&offset+i<list.size();i++){
            String k=list.get(offset+i);int ry=45+13*i;
            Hit h=new Hit(5,ry,105,13,()->go(k));hits.add(h);
            if(h.contains(mx,my)||current.equals(k))g.fill(5,ry,110,ry+13,TEAL);
            text(g,book.label(k),8,ry+2,99,current.equals(k)?GOLD:book.pages.containsKey(k)?LIME:-1);
        }
        text(g,(list.isEmpty()?0:offset+1)+"/"+list.size(),6,195,61,LIME);
        button(g,65,193,20,"★",()->show("stars"));button(g,87,193,20,"◐",()->contrast=!contrast);
        clip(g,118,7,306,188);articleClip=true;
        int end;
        try{end=book.pages.containsKey(current)?article(g,book.pages.get(current),10-scroll):recipe(g,current,10-scroll);}
        finally{articleClip=false;g.disableScissor();}
        maxScroll=Math.max(0,end+scroll-186);scroll=Math.min(scroll,maxScroll);
        if(maxScroll>0){int yy=8+158*scroll/maxScroll;g.fill(305,yy,307,yy+20,TEAL);}
        button(g,119,194,23,"←",this::previous);
        button(g,144,194,27,"≡",()->show("catalog"));
        button(g,173,194,23,stars.contains(current)?"★":"☆",()->{if(!stars.add(current))stars.remove(current);if(mode.equals("stars"))filter();});
        button(g,198,194,28,"ID",()->minecraft.keyboardHandler.setClipboard(current));
        button(g,228,194,33,"→ ?",()->show(current));
        if(book.recipes.containsKey(current)){
            if(book.recipes.get(current).size()>1)button(g,263,194,39,"+1",()->{variant=(variant+1)%book.recipes.get(current).size();scroll=0;});
        }
        else button(g,263,194,39,">",()->{var ids=List.copyOf(book.pages.keySet());go(ids.get((ids.indexOf(current)+1)%ids.size()));});
        if(spread){
            String first=current;
            int oldVariant=variant;
            var ids=List.copyOf(book.pages.keySet());
            int n=ids.indexOf(first);
            String second=n<0?book.articles.getOrDefault(first,home()):ids.get((n+1)%ids.size());
            if(!facing.equals(second)){secondScroll=0;facing=second;}
            g.pose().pushPose();column=199;g.pose().translate(column,0,0);
            current=second;variant=0;palette();
            g.fill(113,0,312,220,DARK);g.fill(115,3,309,217,PAPER);
            if(theme.background()!=null&&!contrast)Panel.image(g,theme.background().toString(),115,3,194,214);
            clip(g,118,7,306,188);articleClip=true;
            try{
                int bottom=article(g,book.pages.get(second),10-secondScroll);
                secondMax=Math.max(0,bottom+secondScroll-186);
                secondScroll=Math.min(secondScroll,secondMax);
            }finally{g.disableScissor();articleClip=false;}
            if(secondMax>0){int yy=8+158*secondScroll/secondMax;g.fill(305,yy,307,yy+20,TEAL);}
            button(g,123,194,178,"← "+book.label(second),()->go(second));
            g.pose().popPose();column=0;current=first;variant=oldVariant;palette();
        }
        search.render(g,mx,my,partial);
        g.pose().popPose();
        if(mx>=92&&mx<109&&my>=6&&my<20)g.renderTooltip(font,Component.literal("Ctrl+D  •  Ctrl +/−  •  "+Math.round(scale*100)+"%"),x,y);
        if(my>=194&&my<=208&&mx>=119&&mx<303){
            String key=mx<143?"back":mx<172?"catalog":mx<197?"bookmark":mx<227?"copy":mx<262?"uses":book.pages.containsKey(current)?"next":"variant";
            if(mx<262||book.pages.containsKey(current)||book.recipes.get(current).size()>1)
                g.renderTooltip(font,Component.translatable("patgui.manual."+key),x,y);
        }
        if(detail!=null)g.renderTooltip(font,detail,x,y);
        else if(tip!=null)g.renderTooltip(font,tip,x,y);
    }
}
