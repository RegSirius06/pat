package pat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** PAT 3 declaration resolver. Reuses the PAT 2 drawing interpreter and raster backends.
 * No objects or inheritance resolution are performed in the Minecraft render loop.
 */
final class PatObjects {
    private static final Set<String> RESERVED = Set.of("w", "h", "t", "frames", "none", "end", "true", "false");
    private static final int MAX_DECLARATIONS = 128;
    private static final int MAX_MEMBERS = 256;
    private static final Map<String,Integer> CONNECTIONS = Map.of("joined_left",0,"joined_right",0,"joined_top",0,"joined_bottom",0);

    private PatObjects() {}

    static PatTexture compile(String source, PatRaster.Backend backend) {
        return new Resolver(source, backend, Map.of(), new PatLimits()).run(false);
    }

    static PatTexture compileConnected(String source, PatRaster.Backend backend, Map<String,Integer> edges, PatLimits limits) {
        return new Resolver(source, backend, edges, limits).run(false);
    }

    static void validateLibrary(String source) {
        new Resolver(source, PatRaster.CPU, connectedLibrary(source)?CONNECTIONS:Map.of(), new PatLimits()).run(true);
    }

    private static String firstLine(String source) {
        return source.lines().map(s -> s.split("//", 2)[0].strip()).filter(s -> !s.isEmpty()).findFirst().orElse("");
    }
    static boolean libraryHeader(String source) { return firstLine(source).matches("patlib\\s+3(?:\\s+connected)?"); }
    private static boolean connectedLibrary(String source) { return firstLine(source).matches("patlib\\s+3\\s+connected"); }

    private record Line(int number, String text, String[] words) {
        Line(int number, String text) { this(number, text, text.split("\\s+")); }
        String op() { return words[0]; }
        PatDiagnostic error(String code, String detail, String help) {
            return PatDiagnostic.object(number, code, detail, text, help);
        }
        void count(int n, String example) {
            if (words.length != n) throw error("001", "Invalid declaration: '" + op() + "'.",
                "Expected: " + example + ". Check the number and order of values.");
        }
    }

    private enum Type { INT, BOOL, COLOR, MATERIAL }
    private record Parameter(Line line, Type type, String name, String defaultValue) {}
    private record Assignment(Line line, String value) {}
    private record Layer(Line line, String name, boolean hidden, boolean abstractLayer,
                         boolean override, boolean over, List<Line> body) {}
    private record Fragment(Line line, String name, List<Line> body) {}

    private static final class Definition {
        final Line line;
        final String name;
        final boolean abstractType;
        String parent;
        Line parentLine, size, background, animation;
        final Map<String,Parameter> parameters = new LinkedHashMap<>();
        final Map<String,Assignment> assignments = new LinkedHashMap<>();
        final Map<String,Layer> layers = new LinkedHashMap<>();
        final Map<String,Fragment> fragments = new LinkedHashMap<>();
        Definition(Line line, String name, boolean abstractType) {
            this.line=line; this.name=name; this.abstractType=abstractType;
        }
    }

    private record Material(Line line, String name, String parent, Map<String,Line> fields) {}
    private record Effective(int depth, Line size, Line background, Line animation, Map<String,Parameter> parameters,
                             Map<String,Assignment> values, Map<String,Layer> layers,
                             Map<String,Fragment> fragments) {}
    private record Bindings(Map<String,Integer> numbers, Map<String,Integer> colors) {}

    /** Synthetic drawing lines retain source origins through both this pass and .patlib expansion. */
    private static final class Drawing {
        final StringBuilder text = new StringBuilder();
        final List<Line> origins = new ArrayList<>();
        void add(Line origin, String command) {
            text.append(command).append('\n'); origins.add(origin);
            if (origins.size() >= PatLimits.MAX_LINES || text.length() > PatLimits.SOURCE_BYTES)
                throw origin.error("009", "Expanded drawing exceeds PAT limits.", "Reduce the number of inherited layers or drawing commands.");
        }
        void add(Line line) { add(line, line.text); }
        PatDiagnostic map(PatDiagnostic error) {
            int i=error.line()-1;
            if(i<0||i>=origins.size())return error;
            Line origin=origins.get(i);
            return error.remap(origin.number,origin.text);
        }
    }

    private static final class Resolver {
        final List<Line> lines = new ArrayList<>();
        final Map<String,Definition> definitions = new LinkedHashMap<>();
        final Map<String,Material> materials = new LinkedHashMap<>();
        final Map<String,Effective> resolved = new HashMap<>();
        final Map<String,Map<String,Integer>> resolvedMaterials = new HashMap<>();
        final Map<String,Integer> materialDepths = new HashMap<>();
        final Map<String,Integer> materialColors = new LinkedHashMap<>();
        final PatLimits limits;
        final Map<String,Integer> edges;
        final PatRaster.Backend backend;
        int pos;

        Resolver(String source, PatRaster.Backend backend, Map<String,Integer> edges, PatLimits limits) {
            PatLimits.checkSource(source);
            this.backend=backend;this.edges=Map.copyOf(edges);this.limits=limits;
            String[] raw=source.split("\\R",-1);
            if(raw.length>PatLimits.MAX_LINES)throw new IllegalArgumentException("PAT line limit exceeded");
            for(int i=0;i<raw.length;i++) {
                String clean=raw[i].split("//",2)[0].strip();
                if(!clean.isEmpty())lines.add(new Line(i+1,clean));
            }
        }

        PatTexture run(boolean library) {
            Line header=take(new Line(1, library?"patlib 3":"pat 3"));
            if(library)libraryMarker(header);
            else { header.count(2,"pat 3"); if(!header.op().equals("pat")||!header.words[1].equals("3"))
                throw header.error("001","Wrong PAT 3 header.","Start the texture with pat 3."); }
            Definition root=new Definition(header,"<texture>",false);
            while(pos<lines.size()) {
                Line l=take(header);
                switch(l.op()) {
                    case "patlib" -> libraryMarker(l);
                    case "texture", "abstract" -> definition(l);
                    case "material" -> material(l);
                    default -> {
                        if(library)throw l.error("002","A PAT 3 library can contain texture or material declarations, not '"+l.op()+"'.","Put concrete texture settings and drawing layers in a .pat file.");
                        member(root,l,true);
                    }
                }
                if(definitions.size()+materials.size()>MAX_DECLARATIONS)
                    throw l.error("009","Too many declarations in this compilation unit.","Keep at most "+MAX_DECLARATIONS+" named materials and textures per compilation unit.");
            }
            for(Material m:materials.values()) {
                var colors=resolveMaterial(m,new HashSet<>());
                for(var entry:colors.entrySet())materialColors.put(m.name+"."+entry.getKey(),entry.getValue());
            }
            // Validate even unused types and overridden parent layers; no guessed arithmetic is executed.
            for(Definition d:definitions.values()) {
                Effective effective=resolve(d,new HashSet<>());
                program(d,effective,true);
            }
            if(library)return null;
            return program(root,resolve(root,new HashSet<>()),false);
        }

        private void libraryMarker(Line l) {
            if(!l.text.matches("patlib\\s+3(?:\\s+connected)?"))
                throw l.error("001","Invalid library header.","Use patlib 3 or patlib 3 connected.");
            if(l.words.length==3&&edges.isEmpty())
                throw l.error("005","This library requires connected-surface inputs.","Include it from a patc 2 source, not a regular texture.");
        }
        private Line take(Line opening) {
            if(pos>=lines.size())throw opening.error("003","Unexpected end of file.","Close the open declaration or drawing block with end.");
            limits.spend(1);
            return lines.get(pos++);
        }
        private boolean end(Line l) { if(!l.op().equals("end"))return false; l.count(1,"end");return true; }
        private String name(Line l,String n) {
            if(!n.matches("[A-Za-z_][A-Za-z0-9_]*")||RESERVED.contains(n)||edges.containsKey(n))
                throw l.error("001","Invalid or reserved name '"+n+"'.","Use letters, digits and underscores, starting with a letter or underscore.");
            return n;
        }
        private <T> void unique(Map<String,T> map,String name,T value,Line l) {
            if(map.putIfAbsent(name,value)!=null)throw l.error("004","Duplicate declaration '"+name+"'.","Declare each name only once in this scope.");
        }

        private void definition(Line l) {
            boolean abs=l.op().equals("abstract");
            int i=abs?2:1;
            if((abs&&(l.words.length<3||!l.words[1].equals("texture")))
                || (l.words.length!=i+1&&l.words.length!=i+3))
                throw l.error("001","Invalid texture declaration.","Use [abstract] texture NAME [extends PARENT].");
            Definition d=new Definition(l,name(l,l.words[i]),abs);
            if(l.words.length==i+3) {
                if(!l.words[i+1].equals("extends"))throw l.error("001","Expected extends before the parent texture.","Example: texture ElectricMachine extends Machine");
                d.parent=name(l,l.words[i+2]); d.parentLine=l;
            }
            unique(definitions,d.name,d,l);
            while(true) { Line next=take(l); if(end(next))break; member(d,next,false); }
        }

        private void material(Line l) {
            if(l.words.length!=2&&l.words.length!=4)
                throw l.error("001","Invalid material declaration.","Use material NAME [extends PARENT], then color NAME #RRGGBB and end.");
            String n=name(l,l.words[1]), parent=null;
            if(l.words.length==4) {
                if(!l.words[2].equals("extends"))throw l.error("001","Expected extends before the parent material.","Example: material Copper extends Steel");
                parent=name(l,l.words[3]);
            }
            Map<String,Line> fields=new LinkedHashMap<>();
            while(true) {
                Line field=take(l); if(end(field))break;
                field.count(3,"color NAME #RRGGBB");
                if(!field.op().equals("color"))throw field.error("002","Materials contain color declarations, not '"+field.op()+"'.","Example: color base #84929C");
                literalColor(field,field.words[2]);
                unique(fields,name(field,field.words[1]),field,field);
                memberLimit(field,fields.size());
            }
            unique(materials,n,new Material(l,n,parent,fields),l);
        }

        private void memberLimit(Line l,int count) {
            if(count>MAX_MEMBERS)throw l.error("009","Too many members in this declaration.","Use at most "+MAX_MEMBERS+" members per texture or material (including inherited members).");
        }
        private void member(Definition d, Line l, boolean root) {
            switch(l.op()) {
                case "extends" -> {
                    l.count(2,"extends PARENT");
                    if(!root||d.parent!=null)throw l.error("004","Unexpected or duplicate extends.","Use one parent in a named texture declaration or one extends line in a .pat file.");
                    d.parent=name(l,l.words[1]);d.parentLine=l;
                }
                case "size" -> { l.count(3,"size WIDTH HEIGHT"); if(d.size!=null)throw duplicate(l); d.size=l; }
                case "background" -> { l.count(2,"background COLOR"); if(d.background!=null)throw duplicate(l); d.background=l; }
                case "animation" -> { if(l.words.length!=3&&l.words.length!=4)throw l.error("001","Invalid animation declaration.","Use animation FRAMES TICKS [interpolate].");if(d.animation!=null)throw duplicate(l);d.animation=l; }
                case "param" -> parameter(d,l);
                case "set" -> { l.count(3,"set PARAMETER VALUE");unique(d.assignments,name(l,l.words[1]),new Assignment(l,l.words[2]),l); }
                case "layer", "private", "abstract", "override" -> layer(d,l);
                case "template" -> {
                    if(l.words.length<2||l.words.length>18)throw l.error("001","Invalid template declaration.","Use template NAME [INTEGER_PARAMETERS], followed by drawing commands and end.");
                    String n=name(l,l.words[1]);unique(d.fragments,n,new Fragment(l,n,drawingBody(l)),l);
                }
                default -> throw PatDiagnostic.unknown("PAT",l.number,l.words,
                    List.of("size","background","animation","param","set","layer","private","abstract","override","template","extends"),"PAT 3 texture");
            }
            memberLimit(l,d.parameters.size()+d.assignments.size()+d.layers.size()+d.fragments.size());
        }
        private PatDiagnostic duplicate(Line l) { return l.error("004","Duplicate '"+l.op()+"' declaration.","Declare this property only once per texture."); }

        private void parameter(Definition d,Line l) {
            if(l.words.length!=3&&l.words.length!=5)throw l.error("001","Invalid parameter declaration.","Use param int|bool|color|material NAME [= VALUE]. Example: param color body = #84929C");
            Type type=switch(l.words[1]) {
                case "int" -> Type.INT; case "bool" -> Type.BOOL; case "color" -> Type.COLOR; case "material" -> Type.MATERIAL;
                default -> throw l.error("005","Unknown parameter type '"+l.words[1]+"'.","Use int, bool, color or material.");
            };
            if(l.words.length==5&&!l.words[3].equals("="))throw l.error("001","Missing = before default value.","Example: param int border = 2");
            String n=name(l,l.words[2]);
            if(type==Type.MATERIAL&&l.words.length!=5)throw l.error("005","A material parameter needs a default palette as its field contract.","Example: param material skin = Steel. Its replacements must provide the same color fields.");
            unique(d.parameters,n,new Parameter(l,type,n,l.words.length==5?l.words[4]:null),l);
        }

        private void layer(Definition d,Line l) {
            boolean hidden=l.op().equals("private"), abs=l.op().equals("abstract"), override=l.op().equals("override");
            int i=l.op().equals("layer")?1:2;
            if(l.words.length<i+1||l.words.length>i+2||(i==2&&!l.words[1].equals("layer")))
                throw l.error("001","Invalid layer declaration.","Use [private|abstract|override] layer NAME [over|replace]. An abstract layer has no body or end.");
            String n=name(l,l.words[i]);
            boolean over=false;
            if(l.words.length==i+2) {
                if(abs||!Set.of("over","replace").contains(l.words[i+1]))throw l.error("001","Invalid layer blend mode.","Choose over or replace on a concrete layer.");
                over=l.words[i+1].equals("over");
            }
            if(abs&&!d.abstractType)throw l.error("006","An abstract layer needs an abstract texture.","Declare abstract texture, or supply a concrete drawing layer.");
            unique(d.layers,n,new Layer(l,n,hidden,abs,override,over,abs?List.of():drawingBody(l)),l);
        }

        /** Drawing blocks are parsed by PAT 2; here only balance their delimiters. */
        private List<Line> drawingBody(Line opening) {
            var body=new ArrayList<Line>();
            int depth=1; boolean matrix=false;
            while(true) {
                Line l=take(opening);
                if(matrix) {
                    if(l.op().equals("end")) { matrix=false;depth--; }
                } else if(l.op().equals("end")) {
                    if(--depth==0) { l.count(1,"end");return List.copyOf(body); }
                } else if(Set.of("if","repeat","for","mirror","over","matrix").contains(l.op())) {
                    if(++depth>PatLimits.MAX_DEPTH)throw l.error("009","Drawing nesting limit exceeded.","Reduce nested drawing blocks.");
                    matrix=l.op().equals("matrix");
                }
                body.add(l);
            }
        }

        private Map<String,Integer> resolveMaterial(Material m, Set<String> active) {
            var cached=resolvedMaterials.get(m.name);if(cached!=null)return cached;
            if(!active.add(m.name)||active.size()>PatLimits.MAX_DEPTH)
                throw m.line.error("007","Cyclic or too deep material inheritance at '"+m.name+"'.","Use a single acyclic parent chain of at most 32 materials.");
            var fields=new LinkedHashMap<String,Integer>();
            int depth=1;
            if(m.parent!=null) {
                Material parent=materials.get(m.parent);
                if(parent==null)throw m.line.error("007","Unknown parent material '"+m.parent+"'.","Declare or include that material first.");
                fields.putAll(resolveMaterial(parent,active));
                depth=materialDepths.get(parent.name)+1;
                if(depth>PatLimits.MAX_DEPTH)throw m.line.error("007","Material inheritance exceeds 32 levels.","Shorten the parent chain.");
            }
            for(var e:m.fields.entrySet())fields.put(e.getKey(),literalColor(e.getValue(),e.getValue().words[2]));
            memberLimit(m.line,fields.size());
            limits.spend(fields.size()+1L);
            var result=Map.copyOf(fields);resolvedMaterials.put(m.name,result);materialDepths.put(m.name,depth);active.remove(m.name);return result;
        }

        private Effective resolve(Definition d,Set<String> active) {
            Effective cached=resolved.get(d.name);if(cached!=null)return cached;
            if(!active.add(d.name)||active.size()>PatLimits.MAX_DEPTH)
                throw d.line.error("007","Cyclic or too deep texture inheritance at '"+d.name+"'.","Use one acyclic parent chain of at most 32 textures.");
            Effective parent=null;
            if(d.parent!=null) {
                Definition p=definitions.get(d.parent);
                if(p==null)throw d.parentLine.error("007","Unknown parent texture '"+d.parent+"'.","Declare it in a .patlib and include that library.");
                parent=resolve(p,active);
            }
            int depth=parent==null?1:parent.depth+1;
            if(depth>PatLimits.MAX_DEPTH)throw d.line.error("007","Texture inheritance exceeds 32 levels.","Shorten the parent chain.");
            var params=new LinkedHashMap<String,Parameter>();
            var values=new LinkedHashMap<String,Assignment>();
            var layers=new LinkedHashMap<String,Layer>();
            var fragments=new LinkedHashMap<String,Fragment>();
            if(parent!=null) {params.putAll(parent.parameters);values.putAll(parent.values);layers.putAll(parent.layers);fragments.putAll(parent.fragments);}
            for(Parameter p:d.parameters.values()) {
                if(params.containsKey(p.name))throw p.line.error("004","Inherited parameter '"+p.name+"' is already declared.","Use set "+p.name+" VALUE instead of redeclaring its type.");
                params.put(p.name,p);
                if(p.defaultValue!=null) {
                    value(p,new Assignment(p.line,p.defaultValue));
                    values.put(p.name,new Assignment(p.line,p.defaultValue));
                }
            }
            for(var e:d.assignments.entrySet()) {
                Parameter p=params.get(e.getKey());Assignment a=e.getValue();
                if(p==null)throw a.line.error("005","Unknown parameter '"+e.getKey()+"'.","Declare a parameter with param TYPE NAME, or check the parent texture.");
                value(p,a);values.put(p.name,a);
            }
            for(Layer l:d.layers.values()) {
                Layer previous=layers.get(l.name);
                if(l.override) {
                    if(previous==null)throw l.line.error("006","No inherited layer named '"+l.name+"'.","Declare a new layer without override, or check the name.");
                    if(previous.hidden)throw l.line.error("006","Cannot override private layer '"+l.name+"'.","Private layers are owned by their declaring texture. Use a public layer or a parameter instead.");
                } else if(previous!=null)throw l.line.error("006","Layer '"+l.name+"' already exists in the parent.","Use override layer to replace a non-private layer, or choose another name.");
                layers.put(l.name,l); // LinkedHashMap keeps the original slot on replacement.
            }
            for(Fragment f:d.fragments.values())unique(fragments,f.name,f,f.line);
            if(!d.abstractType)for(Layer l:layers.values())if(l.abstractLayer)
                throw d.line.error("006","Texture does not implement abstract layer '"+l.name+"'.","Add override layer "+l.name+" followed by drawing commands and end.");
            Line size=d.size!=null?d.size:parent==null?null:parent.size;
            if(size==null)throw d.line.error("001","Texture has no canvas size.","Declare size WIDTH HEIGHT or inherit a texture with a size.");
            Line background=d.background!=null?d.background:parent==null?null:parent.background;
            Line animation=d.animation!=null?d.animation:parent==null?null:parent.animation;
            memberLimit(d.line,params.size()+layers.size()+fragments.size());
            limits.spend(1L+params.size()+layers.size()+fragments.size());
            Effective result=new Effective(depth,size,background,animation,params,values,layers,fragments);
            resolved.put(d.name,result);active.remove(d.name);return result;
        }

        private int value(Parameter p,Assignment a) {
            return switch(p.type) {
                case INT -> {
                    try {yield Integer.parseInt(a.value);}
                    catch(NumberFormatException ex){throw a.line.error("005","Parameter '"+p.name+"' requires a signed 32-bit integer, not '"+a.value+"'.","Example: set "+p.name+" 4");}
                }
                case BOOL -> {
                    if(!Set.of("true","false").contains(a.value))throw a.line.error("005","Parameter '"+p.name+"' requires true or false, not '"+a.value+"'.","Example: set "+p.name+" true");
                    yield a.value.equals("true")?1:0;
                }
                case COLOR -> {
                    Integer material=materialColors.get(a.value);
                    yield material!=null?material:literalColor(a.line,a.value);
                }
                case MATERIAL -> { materialBinding(p,a); yield 0; }
            };
        }
        private Map<String,Integer> materialBinding(Parameter p,Assignment a) {
            Map<String,Integer> contract=resolvedMaterials.get(p.defaultValue);
            Map<String,Integer> chosen=resolvedMaterials.get(a.value);
            if(contract==null)throw p.line.error("005","Unknown default material '"+p.defaultValue+"'.","Declare a material before using it as a parameter contract.");
            if(chosen==null)throw a.line.error("005","Unknown material '"+a.value+"' for parameter '"+p.name+"'.","Use a declared material that provides the fields of "+p.defaultValue+".");
            var fields=new LinkedHashMap<String,Integer>();
            for(String field:new java.util.TreeSet<>(contract.keySet())) {
                if(!chosen.containsKey(field))throw a.line.error("005","Material '"+a.value+"' lacks required color '"+field+"'.","Inherit from "+p.defaultValue+" or define every required color.");
                fields.put(p.name+"."+field,chosen.get(field));
            }
            return fields;
        }
        private int literalColor(Line l,String s) {
            if(s.equals("none"))return 0;
            if(!s.matches("#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?"))throw l.error("005","Invalid color '"+s+"'.","Use #RRGGBB, #RRGGBBAA, none or (for parameters) a declared Material.color such as Steel.base.");
            long n=Long.parseLong(s.substring(1),16);
            return s.length()==7?(int)(0xff000000L|n):(int)((n>>>8)|((n&255)<<24));
        }
        private Bindings bind(Definition d,Effective e,boolean validateOnly) {
            var numbers=new LinkedHashMap<String,Integer>();var colors=new LinkedHashMap<>(materialColors);
            for(Parameter p:e.parameters.values()) {
                Assignment a=e.values.get(p.name);
                if(a==null&&!validateOnly)throw d.line.error("005","Required parameter '"+p.name+"' has no value.","Add set "+p.name+" VALUE (type: "+p.type.name().toLowerCase(java.util.Locale.ROOT)+").");
                if(p.type==Type.MATERIAL) {
                    for(var entry:materialBinding(p,a).entrySet()) {
                        if(colors.putIfAbsent(entry.getKey(),entry.getValue())!=null)
                            throw p.line.error("004","Material parameter '"+p.name+"' collides with a global material name.","Choose a distinct parameter name, for example skin.");
                    }
                } else {
                    int v=a==null?0:value(p,a);
                    (p.type==Type.COLOR?colors:numbers).put(p.name,v);
                }
            }
            return new Bindings(numbers,colors);
        }
        private PatTexture program(Definition d,Effective e,boolean validateOnly) {
            Bindings b=bind(d,e,validateOnly);
            Drawing out=new Drawing();out.add(d.line,"pat 2");out.add(e.size);
            if(e.background!=null)out.add(e.background);
            if(e.animation!=null)out.add(e.animation);
            for(Fragment f:e.fragments.values()) {
                out.add(f.line);for(Line l:f.body)out.add(l);out.add(f.line,"end");
            }
            for(Layer layer:e.layers.values()) {
                if(layer.abstractLayer)continue;
                out.add(layer.line,layer.over?"over":"if 1");
                for(Line l:layer.body)out.add(l);
                out.add(layer.line,"end");
            }
            try {
                return PatLanguage.objectProgram(out.text.toString(),backend,b.numbers,b.colors,limits,validateOnly,edges);
            } catch(PatDiagnostic error) {throw out.map(error);}
        }
    }
}
