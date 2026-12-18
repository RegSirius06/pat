package patgui;
import pat.PatLayout;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import pat.*;
import java.util.*;

final class Gallery extends Screen implements Panel.Data {
    private static final String[] NAMES={"furnace","crafting","trade","alloy"};
    private final Screen parent;
    private PatLayout layout;
    private int page, left, top, offer;
    private boolean automatic=true;
    private final Map<String,ItemStack> items=new HashMap<>();
    private final PatImage arrow=PatCompiler.compile("""
        pat 2
        size 16 16
        background none
        line 1 7 14 7 #B7D3DE
        line 1 8 14 8 #B7D3DE
        line 9 2 14 7 #B7D3DE
        line 9 13 14 8 #B7D3DE
        """);
    Gallery(Screen parent) { super(Component.literal("PAT GUI")); this.parent=parent; }
    @Override public void onClose() { minecraft.setScreen(parent); }
    private void button(String key,int x,int y,int w) {
        addRenderableWidget(Button.builder(text(key),b->{
            press(key);
            b.setMessage(text(key));
        }).bounds(x,y,w,18).build());
    }
    @Override protected void init() {
        layout=PatLayout.load(Gallery.class,"/assets/patgui/gui/"+NAMES[page]+".patgui");
        left=(width-layout.width())/2;
        top=(height-layout.height())/2;
        int mid=width/2;
        for(int i=0;i<4;i++) button(NAMES[i],mid-146+i*74,top-22,72);
        for(var c:layout.cells()) if(c.kind()==PatLayout.Kind.BUTTON) addRenderableWidget(new SkinButton(c,left,top,this));
        button("skins",mid-106,top+layout.height()+4,142);
        button("close",mid+40,top+layout.height()+4,66);
        refresh();
    }
    private void refresh() {
        items.clear();
        items.put("ore",new ItemStack(Items.RAW_IRON,8));
        items.put("coal",new ItemStack(Items.COAL,12));
        items.put("result",new ItemStack(Items.IRON_INGOT,3));
        for(int i=0;i<9;i++) if(i!=4) items.put("recipe."+i,new ItemStack(Items.COBBLESTONE));
        items.put("crafted",new ItemStack(Items.FURNACE));
        items.put("price.0",new ItemStack(Items.EMERALD,offer+1));
        items.put("reward",new ItemStack(List.of(Items.BREAD,Items.APPLE,Items.CARROT).get(offer),6));
        items.put("metal.0",new ItemStack(Items.COPPER_INGOT,3));
        items.put("metal.1",new ItemStack(Items.IRON_INGOT));
        items.put("ingot",new ItemStack(Items.GOLD_INGOT,4));
        items.put("inv.0",new ItemStack(Items.IRON_PICKAXE));
        items.put("inv.1",new ItemStack(Items.TORCH,48));
        items.put("inv.9",new ItemStack(Items.REDSTONE,32));
    }
    @Override public void press(String key) {
        int i=Arrays.asList(NAMES).indexOf(key);
        if(i>=0) { page=i; rebuildWidgets(); return; }
        switch(key) {
            case "skins" -> Vanilla.toggle();
            case "close" -> onClose();
            case "mode" -> automatic=!automatic;
            case "next","previous" -> { offer=Math.floorMod(offer+(key.equals("next")?1:-1),3); refresh(); }
        }
    }
    @Override public double[] series(String key) {
        double[] values=new double[60];
        for(int i=0;i<values.length;i++) values[i]=0.52+0.3*Math.sin(i*.2+value("progress")*Math.PI*2)+0.12*Math.cos(i*.8);
        return values;
    }
    @Override public double value(String key) {
        double p=(net.minecraft.Util.getMillis()%6000)/6000.0;
        return switch(key) {
            case "burn" -> 1-p;
            case "fluid" -> 0.65;
            case "energy" -> 0.84;
            default -> page==3 && !automatic ? 0 : p;
        };
    }
    @Override public Component text(String key) {
        if(key.equals("offer")) return Component.literal((offer+1)+" / 3");
        if(key.equals("skins")) return Component.translatable("patgui.skins").append(": ")
            .append(Component.translatable(Vanilla.enabled()?"options.on":"options.off"));
        if(key.equals("mode")) key=automatic?"auto":"manual";
        return Component.translatable("patgui."+key);
    }
    @Override public PatImage icon(String key) { return arrow; }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        renderBackground(g,mx,my,partial);
        Panel.draw(g,layout,left,top,Component.literal("PAT GUI  /  ").append(text(NAMES[page])).append("  ·  DEMO"),this);
        // Draw native buttons above the opaque panel.
        for(var child:children()) if(child instanceof Button b)
            b.render(g,mx,my,partial);
        PatLayout.Cell hit=null;
        for(var c:layout.cells()) {
            var stack=items.get(c.key());
            int x=left+c.x()+1,y=top+c.y()+1;
            if(stack!=null) {
                g.renderItem(stack,x,y);
                g.renderItemDecorations(font,stack,x,y);
            }
            if(c.kind()!=PatLayout.Kind.ART && c.contains(mx-left,my-top)) hit=c;
        }
        if(hit!=null) {
            var stack=items.get(hit.key());
            if(stack!=null) g.renderTooltip(font,stack,mx,my);
            else if(hint(hit)!=null) g.renderTooltip(font,hint(hit),mx,my);
        }
    }
}
