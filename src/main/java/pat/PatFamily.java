package pat;

import java.util.*;
import static java.lang.Math.*;

/** Material family with deterministic shapes. Art is generated in normalized 16-unit coordinates. */
public record PatFamily(int base,int bright,int edge,long seed,Map<Shape,PatImage> overrides) {
    public enum Shape { ORE, METAL, CRYSTAL, WOOD, PLANT, INGOT, PLATE, GEAR, TOOL, ARMOR }
    public PatFamily {overrides=Map.copyOf(overrides);}
    public PatImage generate(Shape shape,int size){
        if(size<8||size>512)throw new IllegalArgumentException("Expected 8..512");
        if(overrides.containsKey(shape))return overrides.get(shape);
        int[] pixels=new int[size*size];
        var random=new SplittableRandom(seed);
        double[][] veins=new double[3+random.nextInt(5)][3];
        for(var v:veins){
            v[0]=random.nextDouble(2,14);v[1]=random.nextDouble(2,14);v[2]=random.nextDouble(1.3,2.4);
        }
        for(int y=0;y<size;y++)for(int x=0;x<size;x++){
            double u=(x+.5)*16/size-8,v=(y+.5)*16/size-8;
            double radius=hypot(u,v),angle=atan2(v,u);
            boolean inside=switch(shape){
                case ORE,WOOD,METAL->true;
                case PLATE->abs(u)+abs(v)*1.45<7.7;
                case INGOT->abs(u+v*.45)<6.2&&abs(v)<3.6&&abs(u+v*.45)+abs(v)<8.6;
                case GEAR->radius>2.2&&radius<(cos(angle*8)>.1?7.5:5.7);
                case TOOL->abs(u+v)<1.7&&abs(u)<6.5||abs(u-v-7)<2&&abs(u+v)<6;
                case ARMOR->abs(v)<6.7&&(abs(u)<4.8||v<-.5&&abs(u)<7.2)&&!(v< -3&&abs(u)<2.6);
                case CRYSTAL->abs(v)<7.7&&abs(u)<4.8-abs(v)*.52;
                case PLANT->abs(u)<.9&&v> -6||abs(u)<6.8&&abs(v+3-abs(u)*.6)<1.5||abs(u)<5&&abs(v-1-abs(u)*.7)<1.2;
            };
            if(!inside)continue;
            double light=.42-.025*(u+v)+random.nextDouble(-.095,.095);
            int a=base,b=bright;
            switch(shape){
                case ORE->{
                    boolean metal=false;
                    for(var vein:veins){
                        double dx=abs(u+8-vein[0]),dy=abs(v+8-vein[1]);
                        if((seed&1)==0?dx+dy<vein[2]:max(dx,dy)<vein[2]*.74)metal=true;
                    }
                    if(!metal){a=0x343638;b=0x777979;}else light+=.3;
                }
                case WOOD->light+=.18*sin(u*3+sin(v*.86));
                case METAL,PLATE->{
                    light+=.13*cos((u+v)*1.2);
                    if(abs(u)>5.6&&abs(v)>5.6&&hypot(abs(u)-6.5,abs(v)-6.5)<.9)light=.94;
                }
                case CRYSTAL->light+=u<0?.29:-.24;
                case INGOT->{if(v>1)light-=.4;}
                case ARMOR->{if(abs(v-3)<1)light-=.45;}
                default->{}
            }
            pixels[y*size+x]=mix(a,b,light);
        }
        int[] result=pixels.clone();
        int step=max(1,size/32);
        for(int y=0;y<size;y++)for(int x=0;x<size;x++){
            int i=y*size+x;
            if(pixels[i]==0)continue;
            if(x<step||y<step||pixels[i-step]==0||pixels[i-size*step]==0)result[i]=mix(pixels[i],bright,.48);
            if(x>=size-step||y>=size-step||pixels[i+step]==0||pixels[i+size*step]==0)result[i]=mix(pixels[i],edge,.85);
        }
        return new PatImage(size,size,result);
    }
    private static int mix(int a,int b,double weight){
        int value=0xff000000;
        for(int i=0;i<24;i+=8){
            int x=a>>i&255,y=b>>i&255;
            value|=round(x+(y-x)*PatLayout.fraction(weight))<<i;
        }
        return value;
    }
}
