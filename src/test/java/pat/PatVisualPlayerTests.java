package pat;

import java.nio.file.*;
import java.util.*;
import pat.PatTransform.*;

public final class PatVisualPlayerTests {
    private static int checks;
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }
    private static void near(double a,double b) {
        check(Math.abs(a-b)<1e-8, a+" != "+b);
    }
    private static void invalid(String body) {
        try {
            PatRig.parse("patrig 2\n"+body);
            throw new AssertionError("Invalid input accepted: "+body);
        } catch (PatDiagnostic e) {
            check(e.line()>0 && e.code().startsWith("PATRIG"),e.getMessage());
        }
    }
    private static final Affine ROOT=Affine.IDENTITY;
    private static final String PART="part a root factory:block/plate\n";
    public static void main(String[] args) throws Exception {
        Path root=Path.of("examples");
        var report=PatValidator.validate(List.of(root));
        check(report.ok() && report.rigs()>=9 && report.models()>=5,report.toString());
        var path=root.resolve("assets/factory/rigs/turntable.patrig");
        var html=PatHtml.render(path,"rpm=24");
        check(html.contains("\"factory:block/turntable\":{") && html.contains("[\"product\",null,")
                && !html.contains("@FRAMES@"),"preview embeds model and slot");
        check(!PatHtml.render(path,"broken=1").contains("[\"product\",null,"),"preview hides subtree");
        PatRig rig;
        try (var stream=Files.newInputStream(root.resolve("assets/factory/rigs/turntable.patrig"))) {
            rig=PatRig.read(stream);
        }
        check(rig.slots().get("product")==PatRig.ItemContext.FIXED && rig.models().size()==1,"item registration");
        var a=PatApi.visual(rig).set("rpm",60).color("paint",0xff12ab34);
        var b=PatApi.visual(rig);
        var initial=a.frame(ROOT,100);
        check(initial.parts().get("plate").rgb()==0x12ab34,"tint");
        check(initial.parts().get("plate").emission()==6,"light");
        near(initial.parts().get("product").transform().point(Vec3.ZERO).x(),11);
        var rotated=a.frame(ROOT,105);
        var item=rotated.parts().get("product").transform();
        near(item.point(Vec3.ZERO).x(),8);
        near(item.point(Vec3.ZERO).z(),5);
        near(item.vector(new Vec3(0,1,0)).y(),.475);
        near(b.frame(ROOT,105).values().get("degrees"),0);
        near(a.set("running",false).frame(ROOT,105).values().get("degrees"),90);
        near(a.frame(ROOT,300).values().get("degrees"),90);
        a.set("running",true).set("rpm",-60).frame(ROOT,300);
        near(a.frame(ROOT,302.5).values().get("degrees"),45);
        a.animation().pause(302.5);
        near(a.frame(ROOT,500).values().get("degrees"),45);
        a.animation().play(500);
        near(a.set("capacity",0).frame(ROOT,501).values().get("charge"),0);
        check(a.set("broken",true).frame(ROOT,502).parts().isEmpty(),"inherited visibility");
        a.resetIntegrals();
        near(a.frame(ROOT,503).values().get("degrees"),0);
        var formulas=PatRig.parse("""
                patrig 2
                input p_x 0
                input p_y 0
                input p_z 0
                input mode 0
                let t sin(0)+cos(0)+sqrt(4)+pow(2,3)+abs(-1)+mod(-3,4)
                let v lerp(floor(1.2),ceil(2.4),smoothstep(0,1,.5))
                let x max(1,min(3,p_x))+p_y+p_z+mode
                part body root test:block/a
                    layer translucent
                    emission 27
                end
                item secondary body third_person_left_hand
                    visible t > 1
                end
                """);
        var player=PatApi.visual(formulas).vector("p",new Vec3(9,2,1)).set("mode",Thread.State.NEW,e->4);
        var frame=player.frame(ROOT,7);
        near(frame.values().get("t"),13);
        near(frame.values().get("v"),2);
        near(frame.values().get("x"),10);
        check(frame.parts().get("body").layer()==PatRig.Layer.TRANSLUCENT,"layer");
        check(frame.parts().get("body").emission()==15,"light clamp");
        check(frame.parts().size()==2,"multiple parts");
        for (String bad : List.of("let k missing", "let k k+1","let k sin(1,2)","let k 1+",
                "let k sqrt(","input t 1\nlet t 3","let a "+"-".repeat(90)+"1"))
            invalid(bad+"\n"+PART+"end");
        for (String bad : List.of("visible","visible 1\nvisible 0","layer fake","emission xyz","tint 1 1"))
            invalid(PART+bad+"\nend");
        invalid("item a root sideways\nend");
        invalid("item a root fixed\ntint 123\nend");
        invalid("item a root fixed\nend\n"+PART+"end");
        invalid("item a b fixed\nend\nitem b a fixed\nend");
        var recover=PatApi.visual(PatRig.parse("patrig 2\ninput x 1\nintegral angle x\nlet result 1/x\n"+PART+"end"));
        recover.frame(ROOT,0);
        try { recover.set("x",0).frame(ROOT,1); throw new AssertionError("nonfinite"); }
        catch (IllegalArgumentException ex) {check(ex.getMessage().contains("result"),"calculation diagnostic");}
        near(recover.set("x",1).frame(ROOT,2).values().get("angle"),2);
        System.out.println("PASS: "+checks+" visual player checks");
    }
}
