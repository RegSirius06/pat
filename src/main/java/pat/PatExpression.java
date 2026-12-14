package pat;

import java.util.Map;

/** Integer-only expressions: deterministic, checked arithmetic, bounded syntax depth. */
final class PatExpression {
    private final String s;
    private final Map<String,Integer> vars;
    private final PatLimits limits;
    private final boolean syntaxOnly;
    private final boolean checkNames;
    private int pos, depth;
    private PatExpression(String s, Map<String,Integer> vars, PatLimits limits, boolean syntaxOnly, boolean checkNames) {this.checkNames=checkNames;this.s=s;this.vars=vars;this.limits=limits;this.syntaxOnly=syntaxOnly;}
    static int eval(String s,Map<String,Integer> vars,PatLimits limits) {
        return parse(s,vars,limits,false,false);
    }
    /** Parse even unreachable expressions, without inventing values or evaluating arithmetic. */
    static void validate(String s,PatLimits limits) { parse(s,Map.of(),limits,true,false); }
    static void validate(String s, Map<String,Integer> symbols, PatLimits limits) { parse(s,symbols,limits,true,true); }
    private static int parse(String s,Map<String,Integer> vars,PatLimits limits,boolean syntaxOnly,boolean checkNames) {
        if(s.length()>512)throw new IllegalArgumentException("expression too long");
        var p=new PatExpression(s,vars,limits,syntaxOnly,checkNames);
        int value=p.compare();if(p.pos!=s.length())throw p.error("unexpected expression token");return value;
    }
    private IllegalArgumentException error(String message){return new IllegalArgumentException(message+" in expression "+s+" at "+pos);}
    private boolean take(String t){if(s.startsWith(t,pos)){pos+=t.length();return true;}return false;}
    private void enter(){limits.spend(1);if(++depth>32)throw error("expression nesting limit");}
    private int compare(){
        int a=add();
        for(String op:new String[]{"==","!=","<=",">=","<",">"})if(take(op)){int b=add();return switch(op){case "=="->a==b?1:0;case "!="->a!=b?1:0;case "<="->a<=b?1:0;case ">="->a>=b?1:0;case "<"->a<b?1:0;default->a>b?1:0;};}
        return a;
    }
    private int add(){int a=mul();while(true){if(take("+")){int b=mul();a=syntaxOnly?0:Math.addExact(a,b);}else if(take("-")){int b=mul();a=syntaxOnly?0:Math.subtractExact(a,b);}else return a;}}
    private int mul(){int a=unary();while(true){if(take("*")){int b=unary();a=syntaxOnly?0:Math.multiplyExact(a,b);}else if(take("/")){int b=unary();if(!syntaxOnly){if(a==Integer.MIN_VALUE&&b==-1)throw error("integer overflow");a/=b;}}else if(take("%")){int b=unary();if(!syntaxOnly)a%=b;}else return a;}}
    private int unary(){enter();try{if(take("-")){int v=unary();return syntaxOnly?0:Math.negateExact(v);}if(take("+"))return unary();return atom();}finally{depth--;}}
    private int atom(){
        if(take("(")){int n=compare();if(!take(")"))throw error("expected )");return n;}
        int start=pos;
        if(pos<s.length()&&Character.isDigit(s.charAt(pos))){while(pos<s.length()&&Character.isDigit(s.charAt(pos)))pos++;return Integer.parseInt(s.substring(start,pos));}
        while(pos<s.length()&&(Character.isLetterOrDigit(s.charAt(pos))||s.charAt(pos)=='_'))pos++;
        if(pos==start)throw error("expected integer or variable");String name=s.substring(start,pos);
        if(take("(")){
            int a=compare();int b=0,c=0;int argc=1;
            if(take(",")){b=compare();argc++;if(take(",")){c=compare();argc++;}}
            if(!take(")"))throw error("expected )");
            if(syntaxOnly){if(!java.util.Set.of("abs1","min2","max2","clamp3","mod2").contains(name+argc))throw error("unknown function or arity: "+name);return 0;}
            return switch(name+argc){case "abs1"->Math.absExact(a);case "min2"->Math.min(a,b);case "max2"->Math.max(a,b);case "clamp3"->{if(b>c)throw error("inverted clamp");yield Math.max(b,Math.min(c,a));}case "mod2"->Math.floorMod(a,b);default->throw error("unknown function or arity: "+name);};
        }
        if(syntaxOnly){if(checkNames&&!vars.containsKey(name))throw error("unknown variable: "+name);return 0;}
        Integer value=vars.get(name);if(value==null)throw error("unknown variable: "+name);return value;
    }
}
