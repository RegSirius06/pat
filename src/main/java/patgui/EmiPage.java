package patgui;
import dev.emi.emi.api.*;
import dev.emi.emi.api.recipe.*;
import dev.emi.emi.api.stack.*;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.network.chat.Component;

public final class EmiPage extends BasicEmiRecipe {
        final ViewerCard card;
        public EmiPage(EmiRecipeCategory category,ViewerCard card){
            super(category,card.id().getPath().startsWith("/") ? card.id() : card.id().withPrefix("/"),154,76);
            this.card=card;
            catalysts.add(EmiStack.of(card.machine()));
            if(!card.addon().isEmpty())catalysts.add(EmiStack.of(card.addon()));
            for(var options:card.inputs())inputs.add(EmiIngredient.of(options.stream().map(EmiStack::of).toList()));
            if(card.amount()>0)inputs.add(EmiStack.of(card.liquid(),card.amount()));
            var chances=card.process().slots().stream().filter(s->s.role()==pat.PatProcess.Role.OUTPUT||s.role()==pat.PatProcess.Role.BYPRODUCT).toList();
            int i=0;
            for(var out:card.outputs())outputs.add(EmiStack.of(out).setChance((float)chances.get(i++).probability()));
        }
        public void addWidgets(WidgetHolder w){
            var panel=card.panel();
            w.addDrawable(0,0,154,76,(g,x,y,t)->panel.draw(g,0,0));
            for(var cell:panel.layout().slots()){
                var id=cell.key();
                var input=id.equals("fluid")?inputs.getLast():id.startsWith("in")?inputs.get(Integer.parseInt(id.substring(2))):EmiStack.of(panel.items().get(id));
                if(id.startsWith("out"))input=outputs.get(Integer.parseInt(id.substring(3)));
                var slot=w.addSlot(input,cell.x(),cell.y()).drawBack(false);
                if(id.startsWith("out"))slot.recipeContext(this);
            }
        }
    }
