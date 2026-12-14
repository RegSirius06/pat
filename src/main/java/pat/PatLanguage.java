package pat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** PAT 2 parser and bounded interpreter. No arbitrary code execution or side effects. */
final class PatLanguage {
    private PatLanguage() {}
    private record Line(int number, String[] a) {
        IllegalArgumentException error(String message){return PatDiagnostic.error("PAT",number,a,message);}
        void count(int n){if(a.length!=n)throw PatDiagnostic.arity("PAT",number,a,a[0],n,a.length);}
    }
    private record Node(Line line,List<Node> body,List<Node> otherwise,List<Line> rows) {}
    private record Template(List<String> parameters,List<Node> body) {}
    static PatTexture compile(String source,PatRaster.Backend backend){return new Program(source,backend,Map.of(),new PatLimits()).run();}
    static PatTexture compileConnected(String source, PatRaster.Backend backend, Map<String,Integer> edges, PatLimits limits) {
        return new Program(source,backend,Map.copyOf(edges),limits).run();
    }
    /** PAT 3 lowers declarations to ordinary drawing commands with immutable input bindings. */
    static PatTexture objectProgram(String source, PatRaster.Backend backend,
                                    Map<String,Integer> numbers, Map<String,Integer> colors,
                                    PatLimits limits, boolean validateOnly, Map<String,Integer> edges) {
        return new Program(source, backend, edges, limits, numbers, colors, true).run(validateOnly);
    }
    private static final class Program {
        final List<Line> lines=new ArrayList<>();
        final Map<String,Integer> palette=new LinkedHashMap<>();
        final Map<String,Template> templates=new LinkedHashMap<>();
        final PatLimits limits;
        final Map<String,Integer> edges;
        final PatRaster.Backend backend;
        final Map<String,Integer> parameters;
        final boolean strictNames;
        int pos,w,h,frames=1,time=1,background; boolean interpolate, animationSeen;
        String bg="none";
        Program(String source,PatRaster.Backend backend,Map<String,Integer> edges,PatLimits limits){
            this(source,backend,edges,limits,Map.of(),Map.of(),false);
        }
        Program(String source,PatRaster.Backend backend,Map<String,Integer> edges,PatLimits limits,
                Map<String,Integer> parameters,Map<String,Integer> colors,boolean strictNames){
            this.backend=backend;this.edges=edges;this.limits=limits;this.parameters=Map.copyOf(parameters);
            this.strictNames=strictNames;palette.putAll(colors);String[] raw=source.split("\\R",-1);
            if(raw.length>PatLimits.MAX_LINES)throw new IllegalArgumentException("PAT line limit exceeded");
            for(int i=0;i<raw.length;i++){String s=raw[i].split("//",2)[0].strip();if(!s.isEmpty())lines.add(new Line(i+1,s.split("\\s+")));}
        }
        Line take(){if(pos>=lines.size())throw PatDiagnostic.eof("PAT",lines.isEmpty()?1:lines.getLast().number,lines.isEmpty()?new String[0]:lines.getLast().a,"Expected another declaration, matrix row or end.");return lines.get(pos++);}
        boolean peek(String s){return pos<lines.size()&&lines.get(pos).a[0].equals(s);}
        String name(Line l,String s){if(edges.containsKey(s)||(strictNames&&(parameters.containsKey(s)||palette.containsKey(s)))||!s.matches("[A-Za-z_][A-Za-z0-9_]*")||List.of("w","h","t","frames","none").contains(s))throw l.error("invalid/reserved name: "+s);return s;}
        int integer(Line l,String s){try{return Integer.parseInt(s);}catch(NumberFormatException e){throw l.error("expected integer: "+s);}}
        int color(Line l,String s,Map<String,Integer> vars){return color(l,s,vars,false);}
        int color(Line l,String s,Map<String,Integer> vars,boolean syntaxOnly){
            if(s.equals("none")||s.equals("."))return 0;
            if(s.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")){long n=Long.parseLong(s.substring(1),16);return s.length()==7?(int)(0xff000000L|n):(int)((n>>>8)|((n&255)<<24));}
            if(s.startsWith("rgb(")||s.startsWith("rgba(")){
                boolean alpha=s.startsWith("rgba(");if(!s.endsWith(")"))throw l.error("invalid color formula");
                String value=s.substring(alpha?5:4,s.length()-1);List<String> parts=new ArrayList<>();int start=0,depth=0;
                for(int i=0;i<value.length();i++){char c=value.charAt(i);if(c=='(')depth++;else if(c==')')depth--;else if(c==','&&depth==0){parts.add(value.substring(start,i));start=i+1;}}parts.add(value.substring(start));
                if(depth!=0||parts.size()!=(alpha?4:3))throw l.error("invalid RGB(A) arity: "+(alpha?"rgba requires 4":"rgb requires 3")+" channels, found "+parts.size());int[] n={0,0,0,255};
                for(int i=0;i<parts.size();i++){if(syntaxOnly){validateExpression(l,parts.get(i),vars);continue;}n[i]=eval(l,parts.get(i),vars);if(n[i]<0||n[i]>255)throw l.error("color channel "+List.of("red","green","blue","alpha").get(i)+" out of range: "+n[i]+" (expected 0..255)");}
                return n[3]<<24|n[0]<<16|n[1]<<8|n[2];
            }
            Integer c=palette.get(s);if(c==null)throw l.error("unknown color: "+s);return c;
        }
        int eval(Line l,String expression,Map<String,Integer> vars){try{return PatExpression.eval(expression,vars,limits);}catch(ArithmeticException|IllegalArgumentException ex){throw l.error(ex.getMessage()==null?"arithmetic error":ex.getMessage());}}
        PatTexture run(){return run(false);}
        PatTexture run(boolean validateOnly){
            Line header=take();header.count(2);if(!header.a[0].equals("pat")||!header.a[1].equals("2"))throw header.error("expected pat 2");
            Line size=take();size.count(3);if(!size.a[0].equals("size"))throw size.error("expected size WIDTH HEIGHT");
            w=integer(size,size.a[1]);h=integer(size,size.a[2]);try{PatImage.checkSize(w,h);}catch(IllegalArgumentException ex){throw size.error(ex.getMessage());}
            if(!edges.isEmpty() && (w!=h || w>128 || (w & (w-1))!=0))throw size.error("Connected surfaces require a square power-of-two size, at most 128x128");
            Line bgLine=size;
            boolean bgSeen=false;
            while(pos<lines.size()){
                if(peek("background")){Line l=take();l.count(2);if(bgSeen)throw l.error("duplicate background");bgSeen=true;bg=l.a[1];bgLine=l;}
                else if(peek("animation")){Line l=take();if(!edges.isEmpty())throw l.error("Connected surfaces are static; remove the animation declaration");if(animationSeen)throw l.error("duplicate animation");animationSeen=true;if(l.a.length!=3&&l.a.length!=4)throw l.error("animation FRAMES TICKS [interpolate]");frames=integer(l,l.a[1]);time=integer(l,l.a[2]);if(frames<1||frames>PatLimits.MAX_FRAMES||time<1)throw l.error("invalid animation: "+frames+" frame(s), "+time+" tick(s) per frame");if(l.a.length==4){if(!l.a[3].equals("interpolate"))throw l.error("expected interpolate");interpolate=true;}}
                else if(peek("palette")){Line l=take();l.count(1);while(!peek("end")){if(pos>=lines.size())throw PatDiagnostic.eof("PAT",l.number,l.a,"The palette block is missing its closing end.");Line p=take();if(p.a.length!=2)throw PatDiagnostic.arity("PAT",p.number,p.a,"palette-entry",2,p.a.length);String key=p.a[0];if(!key.matches("[A-Za-z0-9_][A-Za-z0-9_-]*")||key.equals("none")||key.equals("end")||key.equals("."))throw p.error("invalid palette name");if(!p.a[1].equals("none")&&!p.a[1].matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?"))throw p.error("palette value must be literal");if(palette.putIfAbsent(key,color(p,p.a[1],Map.of()))!=null)throw p.error("duplicate palette name");}take().count(1);}
                else break;
            }
            try{PatImage.checkSize(w,Math.multiplyExact(h,frames));}catch(ArithmeticException|IllegalArgumentException ex){throw size.error(ex.getMessage());}
            // Top-level templates are declarations, not drawing commands.
            while(peek("template")){
                Line l=take();if(l.a.length<2||l.a.length>18)throw l.error("template NAME [PARAMETERS]");String key=name(l,l.a[1]);List<String> params=new ArrayList<>();for(int i=2;i<l.a.length;i++){String param=name(l,l.a[i]);if(params.contains(param))throw l.error("duplicate parameter");params.add(param);}
                List<Node> body=block(1);requireEnd(l);if(templates.putIfAbsent(key,new Template(List.copyOf(params),body))!=null)throw l.error("duplicate template");
            }
            List<Node> nodes=block(0);if(pos!=lines.size())throw take().error("unexpected block terminator");
            // Validate the entire syntax tree, not just the code executed for a frame.
            Map<String,Integer> symbols=new HashMap<>(Map.of("w",w,"h",h,"t",0,"frames",frames));
            symbols.putAll(edges);symbols.putAll(parameters);
            color(bgLine,bg,symbols,true);
            for(Template template:templates.values()) {
                var local=new HashMap<>(symbols);
                for(String param:template.parameters)local.put(param,0);
                validateNodes(template.body,local);
            }
            validateNodes(nodes,new HashMap<>(symbols));
            if(validateOnly)return null;
            int[] sheet=new int[w*h*frames];
            for(int t=0;t<frames;t++){
                Map<String,Integer> vars=new HashMap<>(Map.of("w",w,"h",h,"t",t,"frames",frames));
                vars.putAll(edges);vars.putAll(parameters);
                background=color(bgLine,bg,vars);var canvas=new PatRaster.Canvas(w,h,background,backend,limits);
                execute(nodes,vars,canvas,false,false,0);
                System.arraycopy(canvas.finish().copyPixels(),0,sheet,t*w*h,w*h);
            }
            return new PatTexture(new PatImage(w,h*frames,sheet),h,time,interpolate);
        }
        void requireEnd(Line opening){if(pos>=lines.size())throw PatDiagnostic.eof("PAT",opening.number,opening.a,"The '"+opening.a[0]+"' block is missing its closing end.");Line l=take();l.count(1);if(!l.a[0].equals("end"))throw l.error("expected end");}
        List<Node> block(int depth){
            if(depth>PatLimits.MAX_DEPTH)throw new IllegalArgumentException("PAT block nesting limit");
            var nodes=new ArrayList<Node>();
            while(pos<lines.size()&&!peek("end")&&!peek("else")){
                Line l=take();String op=l.a[0];List<Node> body=List.of(),other=List.of();List<Line> rows=List.of();
                switch(op){
                    case "repeat","for","if","mirror","over"->{body=block(depth+1);if(op.equals("if")&&peek("else")){take().count(1);other=block(depth+1);}requireEnd(l);}
                    case "matrix"->{var r=new ArrayList<Line>();while(pos<lines.size()&&!peek("end"))r.add(take());requireEnd(l);rows=List.copyOf(r);}
                    case "let","use","pixel","line","rect","outline","ellipse","gradient"->{}
                    default->throw PatDiagnostic.unknown("PAT",l.number,l.a,List.of("let","use","pixel","line","rect","outline","ellipse","gradient","repeat","for","if","mirror","over","matrix"),"texture");
                }
                nodes.add(new Node(l,body,other,rows));
            }
            return List.copyOf(nodes);
        }
        void validateExpression(Line line,String expression,Map<String,Integer> symbols){
            try { if(strictNames)PatExpression.validate(expression,symbols,limits);else PatExpression.validate(expression,limits); }
            catch(IllegalArgumentException ex){throw line.error(ex.getMessage());}
        }
        void validateColor(Line line,String value,Map<String,Integer> symbols){color(line,value,symbols,true);}
        void validateNodes(List<Node> nodes,Map<String,Integer> symbols){
            for(Node node:nodes){
                limits.spend(1);
                Line l=node.line; String[] a=l.a;
                switch(a[0]){
                    case "let" -> {l.count(3);name(l,a[1]);validateExpression(l,a[2],symbols);symbols.put(a[1],0);}
                    case "repeat","for" -> {l.count(a[0].equals("repeat")?3:4);name(l,a[1]);for(int i=2;i<a.length;i++)validateExpression(l,a[i],symbols);}
                    case "if" -> {l.count(2);validateExpression(l,a[1],symbols);}
                    case "over" -> l.count(1);
                    case "mirror" -> {l.count(2);if(!List.of("x","y","xy").contains(a[1]))throw l.error("mirror x|y|xy");}
                    case "use" -> {
                        if(a.length<2)throw l.error("use NAME [ARGUMENTS]");
                        Template template=templates.get(a[1]);
                        if(template==null)throw l.error("unknown template: "+a[1]);
                        if(a.length!=2+template.parameters.size())throw l.error("template arity mismatch: "+a[1]+" requires "+template.parameters.size()+" argument(s) ("+String.join(", ",template.parameters)+"), but received "+(a.length-2));
                        for(int i=2;i<a.length;i++)validateExpression(l,a[i],symbols);
                    }
                    case "matrix" -> {
                        if(a.length!=1){l.count(5);for(int i=1;i<a.length;i++)validateExpression(l,a[i],symbols);}
                        Integer width=a.length==1?Integer.valueOf(w):literal(a[3]);
                        Integer height=a.length==1?Integer.valueOf(h):literal(a[4]);
                        if(height!=null&&(height<1||node.rows.size()!=height))throw l.error("matrix dimensions or row count: expected "+(height==null?"a valid number of":height)+" rows, found "+node.rows.size());
                        if(width!=null&&(width<1||width>w))throw l.error("matrix dimensions out of bounds");
                        for(Line row:node.rows){
                            String[] cells=row.a;
                            if(cells.length==1&&cells[0].length()>1&&(width!=null?cells[0].length()==width:!palette.containsKey(cells[0])&&!cells[0].equals("none")&&compactRow(cells[0])))cells=cells[0].split("");
                            if(width!=null&&cells.length!=width)throw row.error("matrix row must have "+width+" pixels, but found "+cells.length);
                            for(String cell:cells)validateColor(row,cell,symbols);
                        }
                    }
                    case "pixel" -> {l.count(4);validateExpression(l,a[1],symbols);validateExpression(l,a[2],symbols);validateColor(l,a[3],symbols);}
                    case "line","rect","outline","ellipse","gradient" -> {
                        boolean gradient=a[0].equals("gradient");l.count(gradient?8:6);
                        for(int i=1;i<=4;i++)validateExpression(l,a[i],symbols);validateColor(l,a[5],symbols);
                        if(gradient){validateColor(l,a[6],symbols);if(!List.of("x","y").contains(a[7]))throw l.error("gradient axis x|y");}
                    }
                    default -> throw l.error("unknown command: "+a[0]);
                }
                if(!node.body.isEmpty()) {
                    var local=new HashMap<>(symbols);
                    if(a[0].equals("repeat")||a[0].equals("for"))local.put(a[1],0);
                    validateNodes(node.body,local);
                }
                if(!node.otherwise.isEmpty())validateNodes(node.otherwise,new HashMap<>(symbols));
            }
        }
        Integer literal(String s){try{return Integer.valueOf(s);}catch(NumberFormatException e){return null;}}
        boolean compactRow(String s){return s.codePoints().allMatch(ch->ch=='.'||palette.containsKey(Character.toString(ch)));}
        void execute(List<Node> nodes,Map<String,Integer> vars,PatRaster.Canvas c,boolean mx,boolean my,int depth){
            if(depth>PatLimits.MAX_DEPTH)throw new IllegalArgumentException("PAT execution nesting limit");
            for(Node node:nodes){
                limits.spend(1);Line l=node.line;String[] a=l.a;
                switch(a[0]){
                    case "let"->{l.count(3);vars.put(name(l,a[1]),eval(l,a[2],vars));}
                    case "repeat","for"->{boolean repeat=a[0].equals("repeat");l.count(repeat?3:4);String key=name(l,a[1]);int lo=repeat?0:eval(l,a[2],vars);long hi=repeat?(long)eval(l,a[2],vars)-1:eval(l,a[3],vars);if(repeat&&hi< -1)throw l.error("negative repeat");long count=hi-lo+1;if(count<0||count>100_000)throw l.error("loop count out of range");for(long i=lo;i<=hi;i++){limits.spend(1);var local=new HashMap<>(vars);local.put(key,(int)i);execute(node.body,local,c,mx,my,depth+1);}}
                    case "if"->{l.count(2);execute(eval(l,a[1],vars)!=0?node.body:node.otherwise,new HashMap<>(vars),c,mx,my,depth+1);}
                    case "over"->{
                        l.count(1);
                        var layer=new PatRaster.Canvas(w,h,0,backend,limits);
                        execute(node.body,new HashMap<>(vars),layer,mx,my,depth+1);
                        c.over(layer.finish());
                    }
                    case "mirror"->{l.count(2);if(!List.of("x","y","xy").contains(a[1]))throw l.error("mirror x|y|xy");execute(node.body,new HashMap<>(vars),c,mx,my,depth+1);if(a[1].contains("x"))execute(node.body,new HashMap<>(vars),c,!mx,my,depth+1);if(a[1].contains("y"))execute(node.body,new HashMap<>(vars),c,mx,!my,depth+1);if(a[1].equals("xy"))execute(node.body,new HashMap<>(vars),c,!mx,!my,depth+1);}
                    case "use"->{if(a.length<2)throw l.error("use NAME [ARGUMENTS]");Template template=templates.get(a[1]);if(template==null)throw l.error("unknown template: "+a[1]);if(a.length!=2+template.parameters.size())throw l.error("template arity mismatch: "+a[1]+" requires "+template.parameters.size()+" argument(s) ("+String.join(", ",template.parameters)+"), but received "+(a.length-2));var local=new HashMap<>(vars);for(int i=0;i<template.parameters.size();i++)local.put(template.parameters.get(i),eval(l,a[i+2],vars));execute(template.body,local,c,mx,my,depth+1);}
                    case "matrix"->matrix(node,vars,c,mx,my);
                    case "pixel"->{l.count(4);int x=eval(l,a[1],vars),y=eval(l,a[2],vars);point(l,x,y);c.pixel(tx(x,mx),ty(y,my),color(l,a[3],vars));}
                    default->shape(l,vars,c,mx,my);
                }
            }
        }
        void point(Line l,int x,int y){if(x<0||x>=w||y<0||y>=h)throw l.error("point out of bounds: ("+x+","+y+") on a "+w+"x"+h+" canvas");}
        int tx(int x,boolean mirror){return mirror?w-1-x:x;}
        int ty(int y,boolean mirror){return mirror?h-1-y:y;}
        void matrix(Node node,Map<String,Integer> vars,PatRaster.Canvas c,boolean mx,boolean my){
            Line l=node.line;String[] a=l.a;int x=0,y=0,mw=w,mh=h;
            if(a.length!=1){l.count(5);x=eval(l,a[1],vars);y=eval(l,a[2],vars);mw=eval(l,a[3],vars);mh=eval(l,a[4],vars);}
            if(x<0||y<0||mw<1||mh<1||(long)x+mw>w||(long)y+mh>h||node.rows.size()!=mh)throw l.error("matrix dimensions or row count: "+mw+"x"+mh+" at ("+x+","+y+") on a "+w+"x"+h+" canvas; found "+node.rows.size()+" rows");
            for(int j=0;j<mh;j++){Line r=node.rows.get(j);String[] cells=r.a;if(cells.length==1&&cells[0].length()==mw&&mw>1)cells=cells[0].split("");if(cells.length!=mw)throw r.error("matrix row must have "+mw+" pixels, but found "+cells.length);for(int i=0;i<mw;i++)c.pixel(tx(x+i,mx),ty(y+j,my),color(r,cells[i],vars));}
        }
        void shape(Line l,Map<String,Integer> vars,PatRaster.Canvas c,boolean mx,boolean my){
            String[] a=l.a;boolean gradient=a[0].equals("gradient");l.count(gradient?8:6);
            int x=eval(l,a[1],vars),y=eval(l,a[2],vars),u=eval(l,a[3],vars),v=eval(l,a[4],vars);point(l,x,y);point(l,u,v);
            int color=color(l,a[5],vars);int X=tx(x,mx),Y=ty(y,my),U=tx(u,mx),V=ty(v,my);
            switch(a[0]){
                case "line"->c.line(X,Y,U,V,color);
                case "rect"->c.rect(X,Y,U,V,color);
                case "outline"->{c.line(X,Y,U,Y,color);c.line(U,Y,U,V,color);c.line(U,V,X,V,color);c.line(X,V,X,Y,color);}
                case "ellipse"->{int left=Math.min(X,U),right=Math.max(X,U),top=Math.min(Y,V),bottom=Math.max(Y,V);long rw=right-left+1L,rh=bottom-top+1L;long rw2=rw*rw,rh2=rh*rh;limits.spend(rw*rh);for(int j=top;j<=bottom;j++){int first=-1,last=-1;for(int i=left;i<=right;i++){long dx=2L*i-left-right,dy=2L*j-top-bottom;if(dx*dx*rh2+dy*dy*rw2<=rw2*rh2){if(first<0)first=i;last=i;}}if(first>=0)c.rect(first,j,last,j,color);}}
                case "gradient"->{if(!List.of("x","y").contains(a[7]))throw l.error("gradient axis x|y");int end=color(l,a[6],vars);boolean horizontal=a[7].equals("x");int distance=Math.abs(horizontal?u-x:v-y);for(int i=0;i<=distance;i++){int value=mix(color,end,i,distance);if(horizontal){int xx=tx(x+(u>=x?i:-i),mx);c.rect(xx,Y,xx,V,value);}else{int yy=ty(y+(v>=y?i:-i),my);c.rect(X,yy,U,yy,value);}}}
                default->throw l.error("unknown shape");
            }
        }
        int mix(int a,int b,int i,int n){if(n==0)return a;int result=0;for(int shift=0;shift<32;shift+=8){int x=(a>>>shift)&255,y=(b>>>shift)&255;result|=((x*(n-i)+y*i+n/2)/n)<<shift;}return result;}
    }
}
