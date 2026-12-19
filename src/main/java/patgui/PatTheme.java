package patgui;

import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Immutable, scoped palette. Child overrides never change the parent or another provider. */
public record PatTheme(Map<String,Integer> colors,ResourceLocation font,ResourceLocation background) {
    public static final PatTheme PAPER=new PatTheme(Map.of(
            "paper",0xfff7edd1,"ink",0xff172d34,"accent",0xff116962,"panel",0xff102630,
            "highlight",0xff83e4c5,"selection",0xffffc360,"warning",0xffa43612),null,null);
    public static final PatTheme CRYSTAL=PAPER.derive(Map.of("paper",0xffe6f4ff,"panel",0xff282449,
            "accent",0xff534a95,"highlight",0xffa6f6ff,"selection",0xffffdc90),null,null);
    public PatTheme {colors=Map.copyOf(colors);}
    public PatTheme derive(Map<String,Integer> overrides,ResourceLocation font,ResourceLocation background){
        var child=new HashMap<>(colors);child.putAll(overrides);
        return new PatTheme(child,font==null?this.font:font,background==null?this.background:background);
    }
    public PatTheme contrast(){
        return derive(Map.of("paper",-1,"ink",0xff000000,"accent",0xff00275e,"panel",0xff000000,
                "highlight",0xffabffff,"selection",0xffffff00),null,null);
    }
    public int color(String key,int fallback){return colors.getOrDefault(key,fallback);}
    public Component apply(Component text){return font==null?text:text.copy().withStyle(s->s.withFont(font));}
}
