package pat;

import java.util.*;

public final class PatLayoutTests {
    private static int checked;
    private static void check(boolean ok) {
        if(!ok) throw new AssertionError("case "+checked);
        checked++;
    }
    private static void verify(PatLayout l,int slots) {
        check(l.slots().size()==slots);
        BitSet pixels=new BitSet();
        int i=0;
        for(var c:l.cells()) {
            if(c.kind()==PatLayout.Kind.ART) continue;
            check(c.x()>=0 && c.y()>=15 && c.x()+c.w()<=l.width() && c.y()+c.h()<=l.height());
            if(c.slot()>=0) check(c.slot()==i++);
            check(c.contains(c.x(),c.y()) && !c.contains(c.x()+c.w(),c.y()+1));
            for(int y=c.y();y<c.y()+c.h();y++) {
                int start=y*l.width()+c.x();
                check(pixels.get(start,start+c.w()).isEmpty());
                pixels.set(start,start+c.w());
            }
        }
        check(l.cell("inv.0").slot()==slots-9 && l.cell("inv.9").slot()==slots-36);
    }
    public static void main(String[] args) throws Exception {
        String header="patgui 1 #12ABCD\n";
        for(var item:Map.of("furnace",39,"crafting",46,"trade",39,"alloy",41).entrySet())
            verify(PatLayout.parse(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/patgui/gui/"+item.getKey()+".patgui"))),item.getValue());
        for(int x=1;x<=9;x++) for(int y=1;y<=5;y++) {
            var l=PatLayout.parse(header+"row input:a:"+x+"x"+y+" output:b\ninventory");
            verify(l,x*y+37);
            check(l.accent()==0xff12abcd);
        }
        for(String bad:List.of("",header,header+"inventory\nrow bar:x",header+"row input:a output:a",
            header+"row input:a:0x9",header+"row label:a label:b label:c",header+"row tank:t\nrow tank:u\nrow tank:v\ninventory",
            header+"row command:delete",header+"row input:inv.0\ninventory","x".repeat(8193))) {
            try { PatLayout.parse(bad); throw new AssertionError(bad); } catch(IllegalArgumentException expected) { checked++; }
        }
        check(PatLayout.fraction(Double.NaN)==0 && PatLayout.fraction(-0.2)==0 && PatLayout.fraction(4)==1);
        String custom="patgui 2 #ffffff 214 192\n";
        for(var bad:List.of("input:a 0 4 17 18","input:a 0 8 18 18\nbutton:b 4 9 32 18",
            "art:a 0 0 19 19","button:a 5 0 50 20 demo:../file","output:a 2147483647 0 18 18",
            "inventory 1 10","input:a 0 0 18 18\noutput:a 30 0 18 18")) {
            try { PatLayout.parse(custom+bad); throw new AssertionError(bad); }
            catch(IllegalArgumentException expected) { checked++; }
        }
        var atlas=PatAssets.compile(List.of(
            new PatAssets.AssetRoot("gui",java.nio.file.Path.of("src/main/resources/assets")),
            new PatAssets.AssetRoot("guild",java.nio.file.Path.of("pat-guild/resources/assets"))),
            new PatAssets.Cache(1<<20),msg->{throw new AssertionError(msg);});
        for(String kind:List.of("villager","zombie_villager"))
            check(atlas.keys().contains(new PatAssets.Key("patguild","textures/entity/"+kind+"/profession/engineer.png")));
        for(String state:List.of("","_hover","_disabled"))
            check(atlas.keys().contains(new PatAssets.Key("patgui","textures/gui/switch"+state+".png")));
        check(atlas.keys().contains(new PatAssets.Key("patguild","textures/font/meter.png")));
        System.out.println("PATGUI PASS: 4 templates + 45 generated grids, "+checked+" assertions");
    }
}
