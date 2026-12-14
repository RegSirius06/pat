package pat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

/** Negative tests: a compiler which accepts bad input is not a validator. */
public final class PatValidationTests {
    private static final String HEADER = "pat 2\nsize 4 4\n";
    private static int checks;

    private static void check(boolean value, String description) {
        checks++;
        if (!value) throw new AssertionError(description);
    }
    private static void invalid(String body, String message) {
        try {
            PatCompiler.compileTexture(HEADER + body);
            throw new AssertionError("Accepted invalid source: " + body);
        } catch (IllegalArgumentException ex) {
            check(ex.getMessage().contains(message), ex.getMessage());
        }
    }
    private static void diagnostic(Runnable action, String... fragments) {
        try {
            action.run();
            throw new AssertionError("Expected a diagnostic");
        } catch (PatDiagnostic ex) {
            check(ex.line() > 0, "source line present");
            check(!ex.help().isBlank(), "actionable help present: " + ex.getMessage());
            for (String fragment : fragments) check(ex.getMessage().contains(fragment), ex.getMessage());
        }
    }
    private static void write(Path path, String text) throws IOException {
        Files.createDirectories(path.getParent());
        Files.writeString(path, text);
    }
    private static void remove(Path root) throws IOException {
        try (var paths = Files.walk(root)) {
            for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
        }
    }
    public static void main(String[] args) throws IOException {
        diagnostic(() -> PatModel.compile("patm 1\nelement 0 0 0 16 16\n"),
            "PATM-E001", "requires 6 argument(s)", "Z1", "element 0 0 0 16 16 16");
        diagnostic(() -> PatCompiler.compile(HEADER+"pixle 0 0 none"),
            "PAT-E002", "Did you mean 'pixel'?");
        diagnostic(() -> PatCompiler.compile("pat 1\nsize 4 4\nrect 0 0 1 1"),
            "PAT-E001", "COLOR", "rect 0 0 7 7 #FFFFFF");
        diagnostic(() -> PatCompiler.compile(HEADER+"if 1\npixel 0 0 none"),
            "PAT line 3:", "PAT-E003", "missing its closing end");
        diagnostic(() -> PatCompiler.compile(HEADER+"pixel 1+ 0 none"),
            "PAT-E005", "expression 1+", "clamp(x,0,255)");
        diagnostic(() -> PatCompiler.compile(HEADER+"pixel unknown 0 none"),
            "unknown variable", "Built-ins: w, h, t, frames");
        diagnostic(() -> PatCompiler.compile(HEADER+"pixel 0 0 rgb(256,0,0)"),
            "PAT-E006", "red out of range: 256", "0..255");
        diagnostic(() -> PatCompiler.compile(HEADER+"pixel 4 0 none"),
            "PAT-E007", "(4,0) on a 4x4 canvas", "WIDTH-1");
        diagnostic(() -> PatCompiler.compile(HEADER+"animation 0 1"),
            "PAT-E010", "1..256 frames");
        diagnostic(() -> PatModel.compile("patm 1\nelement 0 0 0 16 16 33\n"),
            "PATM-E011", "33 (expected -16..32)");
        diagnostic(() -> PatModel.compile("patm 1\nelement 0 0 0 16 16 16\nfaces #skin"),
            "PATM-E003", "element block is missing its closing end");
        diagnostic(() -> PatCompiler.compile(HEADER+"palette\nsteel #123456"),
            "PAT line 3:", "palette block is missing its closing end");
        invalid("if 0\npixel 0 0\nend", "Missing 1 value(s)");
        invalid("if 1\npixel 0 0 none\nelse\npixel 1+ 0 none\nend", "expression");
        invalid("repeat i 0\nrect 0 0 1 1 #ABCDEFZ\nend", "unknown color");
        invalid("template spare x\npixel x 0 rgb(1,2)\nend", "arity");
        invalid("template spare x\npixel x 0 rgb(bad(1),2,3)\nend", "unknown function");
        invalid("template spare x\nuse unknown x\nend", "unknown template");
        invalid("if 0\nmirror z\nend\nend", "mirror x|y|xy");
        invalid("if 0\ngradient 0 0 1 1 none #FFFFFF z\nend", "gradient axis");
        invalid("if 0\nmatrix 0 0 2 2\n. .\nend\nend", "row count");
        invalid("if 0\nmatrix 0 0 2 1\n. . .\nend\nend", "matrix row");
        invalid("template a x\nend\nif 0\nuse a\nend", "arity");
        invalid("pixel 4 0 none", "PAT line 3");
        invalid("animation 3 1\nif t==2\nlet x 1/0\nend", "zero");
        // Syntax pass must not evaluate unreachable code with invented values.
        check(PatCompiler.compile(HEADER+"template spare x\npixel x/0 0 none\nend\nif 0\nlet x 1/0\nend").width()==4,
            "do not execute unreachable code");
        check(PatCompiler.compile(HEADER+"let a 2\nmatrix 0 0 a 1\n..\nend").width()==4, "dynamic matrix dimensions");
        check(PatCompiler.compile(HEADER+"let a 1\nmatrix 0 0 a 1\n#112233\nend").argb(0,0)==0xff112233,
            "dynamic one-cell matrix");
        check(PatCompiler.compile(HEADER+"let a 1\npixel 0 0 rgb(clamp(a,0,255),2,3)").argb(0,0)==0xff010203,
            "valid formulas unchanged");
        Path tmp=Files.createTempDirectory("pat-validation-");
        try {
            Path root=tmp.resolve("resources"), root2=tmp.resolve("generated"), ns=root.resolve("assets/sample");
            Path tex=ns.resolve("textures/item/good.pat"), lib=ns.resolve("patlib/shared.patlib");
            Path model=ns.resolve("models/item/good.patm");
            write(tex, HEADER+"include ../../patlib/shared.patlib\nuse dot 1\n");
            write(lib, "// library\ntemplate dot x\npixel x 0 #FFFFFF\nend\n");
            write(model,"patm 1\nparent minecraft:item/generated\n");
            var ok=PatValidator.validate(List.of(root));
            check(ok.ok()&&ok.textures()==1&&ok.models()==1&&ok.libraries()==1,"valid project");
            check(PatValidator.validate(List.of(tmp.resolve("absent"))).ok(),"empty source set");
            write(lib,"// library\ntemplate dot x\npixel x+ 0 #FFFFFF\nend\n");
            var bad=PatValidator.validate(List.of(root));
            check(!bad.ok()&&bad.errors().size()==1,"bad include rejected");
            check(bad.errors().getFirst().contains(lib+":3:"),"physical include line: "+bad.errors());
            check(bad.errors().getFirst().contains("included by "+tex),"include caller diagnostic");
            check(bad.errors().getFirst().contains("PAT-E005") && bad.errors().getFirst().contains("Help:"), "mapped structured diagnostic");
            try { PatCompiler.compileTexture(tex); throw new AssertionError("bad file accepted by CLI entrypoint"); }
            catch (IllegalArgumentException ex) {
                check(ex.getMessage().contains(lib+":3:"), "CLI include origin");
                check(ex.getMessage().contains("PAT-E005"), "CLI diagnostic code");
            }
            write(lib,"template dot x\npixel x 0 #FFFFFF\nend\n");
            write(ns.resolve("textures/item/bad.pat"),HEADER+"unknown\n");
            write(ns.resolve("models/item/bad.patm"),"patm 1\nunknown\n");
            var multiple=PatValidator.validate(List.of(root));
            check(multiple.errors().size()==2,"collect errors across files: "+multiple.errors());
            check(multiple.errors().stream().anyMatch(s->s.contains("bad.pat:3:")),"texture location");
            check(multiple.errors().stream().anyMatch(s->s.contains("bad.patm:2:")),"model location");
            Files.delete(ns.resolve("textures/item/bad.pat"));
            Files.delete(ns.resolve("models/item/bad.patm"));
            Path unused=ns.resolve("patlib/unused.patlib");write(unused,"nonsense\n");
            check(PatValidator.validate(List.of(root)).errors().getFirst().contains("not included"),"orphan library rejected");
            Files.delete(unused);
            Path misplaced=ns.resolve("wrong/missing.pat");write(misplaced,HEADER);
            check(PatValidator.validate(List.of(root)).errors().getFirst().contains("belongs in"),"misplaced texture rejected");
            Files.delete(misplaced);
            write(root2.resolve("assets/sample/pat/item/good.pat"),HEADER);
            check(PatValidator.validate(List.of(root,root2)).errors().getFirst().contains("duplicate generated resource"),"duplicate resource across roots");
            remove(root2);
            write(tex,HEADER+"include ../../patlib/absent.patlib\n");
            check(PatValidator.validate(List.of(root)).errors().stream().anyMatch(s->s.contains(tex+":3:") && s.contains("PAT-I004")),"missing include call location and help");
            write(tex,HEADER+"include\n");
            check(PatValidator.validate(List.of(root)).errors().stream().anyMatch(s->s.contains(tex+":3:") && s.contains("PAT-I006")),"incomplete include diagnosis");
        } finally { remove(tmp); }
        System.out.println("PASS: "+checks+" strict validation assertions (inactive syntax, diagnostics, asset roots, includes)");
    }
}
