package pat;

import java.util.*;

/** Deterministic shader-free approximation for a surface and ordered overlays. */
public record PatFinish(double brightness,double opacity,double emission,double roughness,
                        double reflection,List<Layer> layers) {
    public enum Weather {
        OXIDE(0x489278),DIRT(0x654738),DAMAGE(0x412d22),HEAT(0xff6d21),
        WATER(0x436ba7),FROST(0xc9f0ff),SOOT(0x211f29);
        public final int rgb;
        Weather(int rgb){this.rgb=rgb;}
    }
    public record Layer(int rgb,double amount) {
        public Layer(Weather weather,double amount){this(weather.rgb,amount);}
    }
    public PatFinish {
        layers=List.copyOf(layers);
        if(!Double.isFinite(brightness)||brightness<0||!(opacity>=0&&opacity<=1)
                ||!(emission>=0&&emission<=15)||!(roughness>=0&&roughness<=1)||!(reflection>=0&&reflection<=1))
            throw new IllegalArgumentException("Invalid finish");
    }
    public int tint(int argb,double incidence){
        int value=(int)Math.round((argb>>>24)*opacity)<<24;
        double shine=Math.pow(1-PatLayout.fraction(incidence),3)*reflection*(1-roughness);
        for(int shift=0;shift<=16;shift+=8){
            double x=(argb>>shift)&255;
            for(var layer:layers)x+=(((layer.rgb>>shift)&255)-x)*PatLayout.fraction(layer.amount);
            value|=Math.clamp(Math.round(x*brightness*(1-shine)+255*shine),0,255)<<shift;
        }
        return value;
    }
}
