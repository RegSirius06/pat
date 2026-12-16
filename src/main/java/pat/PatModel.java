package pat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Optional PATM shorthand for vanilla JSON cuboid models. Does not implement a renderer. */
public final class PatModel {
    private static final List<String> FACES=List.of("north","south","west","east","up","down");
    private static final Set<String> AXES=Set.of("x","y","z");
    private PatModel(){}
    record Line(int number,String[] a){
        IllegalArgumentException error(String message){return PatDiagnostic.error("PATM",number,a,message);}
        void count(int n){if(a.length!=n)throw PatDiagnostic.arity("PATM",number,a,a[0],n,a.length);}
    }
    private static final class Element {
        final String from,to;
        final Map<String,String> faces=new LinkedHashMap<>();
        String rotation,shade,light,collision;
        boolean emissive;
        Element(String from,String to){this.from=from;this.to=to;}
        String json(){return "{\"from\":"+from+",\"to\":"+to+(rotation==null?"":",\"rotation\":"+rotation)+(shade==null?(emissive?",\"shade\":false":""):",\"shade\":"+shade)+(light==null?"":",\"neoforge_data\":"+light)+",\"faces\":"+object(faces)+"}";}
    }
    /** Texture references must use an explicit namespace or an alias (#name). */
    public static String compile(String source){
        return compile(source, false);
    }
    static String compile(String source, boolean library){
        return compile(source,library,null);
    }
    static String compile(String source, boolean library, List<PatCollision.Box> boxes){
        List<Line> lines=lines(source);
        if(library) return PatGeometry.compile(lines,true,null);
        if(List.of(lines.getFirst().a).equals(List.of("patm","2"))) return PatGeometry.compile(lines,false,boxes);
        return compileFlat(lines,boxes);
    }
    static List<Line> lines(String source) {
        PatLimits.checkSource(source);String[] raw=source.split("\\R",-1);if(raw.length>PatLimits.MAX_LINES)throw new IllegalArgumentException("PATM line limit");
        List<Line> lines=new ArrayList<>();for(int i=0;i<raw.length;i++){String s=raw[i].split("//",2)[0].strip();if(!s.isEmpty())lines.add(new Line(i+1,s.split("\\s+")));}
        if(lines.isEmpty())throw PatDiagnostic.eof("PATM",1,new String[0],"The model must begin with patm 1 or patm 2.");
        return lines;
    }
    static String compileFlat(List<Line> lines,List<PatCollision.Box> boxes) {
        if(!List.of(lines.getFirst().a).equals(List.of("patm","1")))throw lines.getFirst().error("expected patm 1");
        String parent=null,ao=null,renderType=null;Map<String,String> textures=new LinkedHashMap<>();List<String> elements=new ArrayList<>();Element current=null;Line opening=null;
        for(int i=1;i<lines.size();i++){
            Line l=lines.get(i);String[] a=l.a;
            if(current!=null){
                switch(a[0]){
                    case "face","faces"->{
                        boolean all=a[0].equals("faces");int base=all?2:3;
                        if(a.length!=base&&a.length!=base+4&&a.length!=base+5)throw l.error("face DIRECTION #ALIAS [U0 V0 U1 V1 [ROTATION]] or faces #ALIAS ...");
                        String tex=a[all?1:2];if(!tex.matches("#[a-zA-Z0-9_]+"))throw l.error("face must reference texture alias");
                        String value="{\"texture\":"+quote(tex)+(a.length>=base+4?",\"uv\":"+vector(l,base,4,0,16):"");
                        if(a.length==base+5){if(!Set.of("0","90","180","270").contains(a[base+4]))throw l.error("face rotation must be 0, 90, 180 or 270");value+=",\"rotation\":"+a[base+4];}
                        value+="}";List<String> dirs=all?FACES:List.of(a[1]);
                        for(String dir:dirs){if(!FACES.contains(dir))throw l.error("invalid face direction: "+dir);if(current.faces.putIfAbsent(dir,value)!=null)throw l.error("duplicate face "+dir);}
                    }
                    case "rotation"->{l.count(7);if(current.rotation!=null||!AXES.contains(a[4]))throw l.error("invalid or duplicate rotation");String angle=number(l,a[5],-45,45);if(!Set.of("-45","-22.5","0","22.5","45").contains(angle))throw l.error("invalid element angle");current.rotation="{\"origin\":"+vector(l,1,3,-16,32)+",\"axis\":"+quote(a[4])+",\"angle\":"+angle+",\"rescale\":"+bool(l,a[6])+"}";}
                    case "emissive","light"->{
                        boolean full=a[0].equals("emissive");l.count(full?1:3);
                        if(current.light!=null)throw l.error("duplicate element light declaration");
                        current.light=full?lightData(15,15):lightData(light(l,a[1]),light(l,a[2]));
                        current.emissive=full;

                    }
                    case "face_light","face_emissive"->{
                        boolean full=a[0].equals("face_emissive");l.count(full?2:4);
                        String face=current.faces.get(a[1]);
                        if(face==null)throw l.error("Declare face "+a[1]+" before applying its light");
                        if(face.contains("\"neoforge_data\""))throw l.error("duplicate face light declaration");
                        current.faces.put(a[1],face.substring(0,face.length()-1)+",\"neoforge_data\":"+(full?lightData(15,15):lightData(light(l,a[2]),light(l,a[3])))+"}");
                    }
                    case "collision" -> {
                        l.count(2);
                        if(current.collision!=null) throw l.error("Define collision only once per element");
                        current.collision=bool(l,a[1]);
                    }
                    case "shade"->{l.count(2);if(current.shade!=null)throw l.error("duplicate shade");current.shade=bool(l,a[1]);}
                    case "end" -> {
                        l.count(1);
                        if(current.faces.isEmpty()) throw l.error("element has no faces");
                        if("true".equals(current.collision)) {
                            if(current.rotation!=null) throw opening.error("Static collision requires an axis-aligned element without rotation");
                            var box=PatCollision.parse(opening);
                            if(boxes!=null) boxes.add(box);
                        }
                        elements.add(current.json());current=null;
                    }
                    default->throw PatDiagnostic.unknown("PATM",l.number,a,List.of("face","faces","rotation","shade","collision","emissive","light","face_light","face_emissive","end"),"element");
                }
            }else{
                switch(a[0]){
                    case "parent"->{l.count(2);if(parent!=null)throw l.error("duplicate parent");parent=resource(l,a[1]);}
                    case "ambientocclusion"->{l.count(2);if(ao!=null)throw l.error("duplicate ambientocclusion");ao=bool(l,a[1]);}
                    case "render_type"->{l.count(2);if(renderType!=null)throw l.error("duplicate render_type");renderType=resource(l,a[1]);}
                    case "texture"->{l.count(3);if(!a[1].matches("[a-zA-Z0-9_]+"))throw l.error("invalid texture alias");String ref=a[2].matches("#[a-zA-Z0-9_]+")?a[2]:resource(l,a[2]);if(textures.putIfAbsent(a[1],quote(ref))!=null)throw l.error("duplicate texture alias");}
                    case "element"->{l.count(7);if(elements.size()>=256)throw l.error("element limit");String from=vector(l,1,3,-16,32),to=vector(l,4,3,-16,32);for(int j=0;j<3;j++)if(new BigDecimal(a[1+j]).compareTo(new BigDecimal(a[4+j]))>0)throw l.error("from must not exceed to");current=new Element(from,to);opening=l;}
                    default->throw PatDiagnostic.unknown("PATM",l.number,a,List.of("parent","ambientocclusion","render_type","texture","element"),"model");
                }
            }
        }
        if(current!=null)throw PatDiagnostic.eof("PATM",opening.number,opening.a,"The element block is missing its closing end.");
        if(parent==null&&elements.isEmpty())throw lines.getFirst().error("PATM requires a parent or elements");
        List<String> fields=new ArrayList<>();if(parent!=null)fields.add("\"parent\":"+quote(parent));if(ao!=null)fields.add("\"ambientocclusion\":"+ao);if(renderType!=null)fields.add("\"render_type\":"+quote(renderType));if(!textures.isEmpty())fields.add("\"textures\":"+object(textures));if(!elements.isEmpty())fields.add("\"elements\":["+String.join(",",elements)+"]");
        return "{"+String.join(",",fields)+"}\n";
    }
    private static int light(Line l,String s){
        if(!s.matches("[0-9]{1,2}"))throw l.error("Light level must be an integer from 0 to 15: "+s);
        int level=Integer.parseInt(s);if(level>15)throw l.error("Light level must be an integer from 0 to 15: "+s);return level;
    }
    private static String lightData(int block,int sky){return "{\"block_light\":"+block+",\"sky_light\":"+sky+",\"ambient_occlusion\":false}";}
    private static String quote(String s){return "\""+s+"\"";} // All inputs restricted to safe ASCII syntax.
    private static String object(Map<String,String> map){List<String> fields=new ArrayList<>();map.forEach((k,v)->fields.add(quote(k)+":"+v));return "{"+String.join(",",fields)+"}";}
    private static String resource(Line l,String s){int colon=s.indexOf(':');if(colon<1)throw l.error("resource needs namespace:path");try{new PatAssets.Key(s.substring(0,colon),s.substring(colon+1));}catch(IllegalArgumentException ex){throw l.error(ex.getMessage());}return s;}
    private static String bool(Line l,String s){if(!s.equals("true")&&!s.equals("false"))throw l.error("expected true/false, found "+s);return s;}
    private static String number(Line l,String s,int min,int max){if(!s.matches("-?[0-9]{1,3}(\\.[0-9]{1,6})?"))throw l.error("invalid decimal "+s);var n=new BigDecimal(s);if(n.compareTo(BigDecimal.valueOf(min))<0||n.compareTo(BigDecimal.valueOf(max))>0)throw l.error("number out of range: "+s+" (expected "+min+".."+max+")");return n.stripTrailingZeros().toPlainString();}
    private static String vector(Line l,int start,int n,int min,int max){List<String> values=new ArrayList<>();for(int i=0;i<n;i++)values.add(number(l,l.a[start+i],min,max));return "["+String.join(",",values)+"]";}
}
