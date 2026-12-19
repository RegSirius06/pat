package patgui;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import pat.PatLayout;
import java.util.*;

public final class ProcessLayout {
    private ProcessLayout(){}
    private static final Map<Integer,PatLayout> layouts=new HashMap<>();
    public static RecipePanel of(ItemStack machine,ItemStack addon,List<List<ItemStack>> inputs,List<ItemStack> outputs,pat.PatProcess process){
        if(inputs.size()>6||outputs.size()>3)throw new IllegalArgumentException("Compact process layout supports six inputs and three outputs");
        boolean liquid=process.slots().stream().anyMatch(s->s.medium()==pat.PatProcess.Medium.FLUID&&s.role()==pat.PatProcess.Role.INPUT);
        int key=(liquid?1000:0)+100*inputs.size()+10*outputs.size()+(!addon.isEmpty()?1:0);
        PatLayout layout=layouts.computeIfAbsent(key,ignored->{
            StringBuilder text=new StringBuilder("patgui 2 #50C9AE 154 76\ninput:machine 6 16 18 18\n");
            if(liquid)text.append("input:fluid 30 37 18 18\n");
            if(!addon.isEmpty())text.append("input:drive 6 37 18 18\n");
            for(int i=0;i<inputs.size();i++)text.append("input:in"+i+" "+(30+20*i)+" 16 18 18\n");
            for(int i=0;i<outputs.size();i++)text.append("output:out"+i+" "+(90+20*i)+" 37 18 18\n");
            return PatLayout.parse(text+"label:arrow 65 39 20 14\nlabel:detail 6 58 143 13\n");
        });
        Map<String,ItemStack> items=new HashMap<>();
        items.put("machine",machine);
        if(liquid)items.put("fluid",ItemStack.EMPTY);
        if(!addon.isEmpty())items.put("drive",addon);
        for(int i=0;i<inputs.size();i++)items.put("in"+i,inputs.get(i).getFirst());
        for(int i=0;i<outputs.size();i++)items.put("out"+i,outputs.get(i));
        return new RecipePanel(layout,machine.getHoverName(),new Panel.Data(){
            public Component text(String key){return Component.literal(key.equals("arrow")?"→":process.metrics().getOrDefault("info",""));}
        },items);
    }
}
