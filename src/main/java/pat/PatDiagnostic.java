package pat;

import java.util.List;
import java.util.Map;

/** One source-level error. Shared by the CLI, Gradle and game resource loader. */
public final class PatDiagnostic extends IllegalArgumentException {
    private final String language, code, detail, source, help;
    private final int line;

    private PatDiagnostic(String language, int line, String code, String detail, String source, String help) {
        super(language + " line " + line + ": " + render(code, detail, source, help));
        this.language = language;
        this.line = line;
        this.code = code;
        this.detail = detail;
        this.source = source;
        this.help = help;
    }

    static PatDiagnostic rig(int line, String code, String detail, String source, String help) {
        return new PatDiagnostic("PATRIG", line, "PATRIG-" + code, detail, source, help);
    }

    static PatDiagnostic object(int line, String code, String detail, String source, String help) {
        return new PatDiagnostic("PAT", line, "PAT-O" + code, detail, source, help);
    }

    PatDiagnostic remap(int originalLine, String originalSource) {
        return new PatDiagnostic(language, originalLine, code, detail, originalSource, help);
    }

    public String language() { return language; }
    public int line() { return line; }
    public String code() { return code; }
    public String detail() { return detail; }
    public String source() { return source; }
    public String help() { return help; }

    public String at(String file, int physicalLine) {
        return file + ":" + physicalLine + ": " + render(code, detail, source, help);
    }

    private static String render(String code, String detail, String source, String help) {
        return "error [" + code + "]: " + detail
            + (source.isEmpty() ? "" : "\n  | " + source)
            + (help.isEmpty() ? "" : "\n  Help: " + help);
    }

    private record Form(String syntax, String example) {}
    private static final Map<String, Form> FORMS = Map.ofEntries(
        Map.entry("pat", new Form("pat 1|2|3|4", "pat 2")),
        Map.entry("patm", new Form("patm 1|2", "patm 1")),
        Map.entry("paste", new Form("paste NAME X Y [OPTIONS]", "paste label 0 0 crop 0 0 8 8")),
        Map.entry("image", new Form("image NAME [PATH.pat]", "image dial ../item/dial.pat")),
        Map.entry("model", new Form("model NAME [extends BASE]", "model Copper extends Steel")),
        Map.entry("export", new Form("export NAME", "export Copper")),
        Map.entry("size", new Form("size WIDTH HEIGHT", "size 16 16")),
        Map.entry("background", new Form("background COLOR", "background none")),
        Map.entry("palette", new Form("palette", "palette")),
        Map.entry("palette-entry", new Form("NAME COLOR", "steel #84929C")),
        Map.entry("pixel", new Form("pixel X Y COLOR", "pixel 2 3 #FFFFFF")),
        Map.entry("line", new Form("line X0 Y0 X1 Y1 COLOR", "line 0 0 7 7 #FFFFFF")),
        Map.entry("rect", new Form("rect X0 Y0 X1 Y1 COLOR", "rect 0 0 7 7 #FFFFFF")),
        Map.entry("outline", new Form("outline X0 Y0 X1 Y1 COLOR", "outline 0 0 7 7 #FFFFFF")),
        Map.entry("ellipse", new Form("ellipse X0 Y0 X1 Y1 COLOR", "ellipse 0 0 7 7 #FFFFFF")),
        Map.entry("gradient", new Form("gradient X0 Y0 X1 Y1 START_COLOR END_COLOR AXIS", "gradient 0 0 7 7 #000000 #FFFFFF x")),
        Map.entry("matrix", new Form("matrix OR matrix X Y WIDTH HEIGHT", "matrix 0 0 4 4")),
        Map.entry("animation", new Form("animation FRAMES TICKS [interpolate]", "animation 4 2 interpolate")),
        Map.entry("template", new Form("template NAME [PARAMETERS]", "template screw x y")),
        Map.entry("use", new Form("use NAME [ARGUMENTS]", "use screw 1 2")),
        Map.entry("let", new Form("let NAME EXPRESSION", "let radius 4")),
        Map.entry("repeat", new Form("repeat NAME COUNT", "repeat i 4")),
        Map.entry("for", new Form("for NAME START END", "for i 0 3")),
        Map.entry("if", new Form("if EXPRESSION", "if t%2==0")),
        Map.entry("mirror", new Form("mirror x|y|xy", "mirror x")),
        Map.entry("else", new Form("else", "else")),
        Map.entry("end", new Form("end", "end")),
        Map.entry("parent", new Form("parent NAMESPACE:PATH", "parent minecraft:item/generated")),
        Map.entry("ambientocclusion", new Form("ambientocclusion true|false", "ambientocclusion false")),
        Map.entry("texture", new Form("texture ALIAS NAMESPACE:PATH", "texture steel sample:block/steel")),
        Map.entry("element", new Form("element X0 Y0 Z0 X1 Y1 Z1", "element 0 0 0 16 16 16")),
        Map.entry("face", new Form("face DIRECTION #ALIAS [U0 V0 U1 V1 [ROTATION]]", "face north #steel 0 0 16 16")),
        Map.entry("faces", new Form("faces #ALIAS [U0 V0 U1 V1 [ROTATION]]", "faces #steel 0 0 16 16")),
        Map.entry("rotation", new Form("rotation X Y Z AXIS ANGLE RESCALE", "rotation 8 8 8 y 22.5 true")),
        Map.entry("emissive", new Form("emissive", "emissive")),
        Map.entry("light", new Form("light BLOCK SKY", "light 15 15")),
        Map.entry("face_emissive", new Form("face_emissive DIRECTION", "face_emissive north")),
        Map.entry("face_light", new Form("face_light DIRECTION BLOCK SKY", "face_light north 12 0")),
        Map.entry("render_type", new Form("render_type NAMESPACE:PATH", "render_type minecraft:translucent")),
        Map.entry("collision", new Form("collision true|false", "collision true")),
        Map.entry("shade", new Form("shade true|false", "shade false")),
        Map.entry("include", new Form("include RELATIVE_PATH.patlib", "include ../../patlib/shared.patlib"))
    );

    private static String syntax(String command) {
        Form form = FORMS.get(command);
        return form == null ? "" : "Expected: " + form.syntax + ". Example: " + form.example;
    }

    static PatDiagnostic arity(String language, int line, String[] tokens, String command, int expected, int actual) {
        boolean palette = command.equals("palette-entry");
        int prefix = palette ? 0 : 1;
        String label = palette ? "A palette entry" : "Command '" + command + "'";
        String help = syntax(command);
        Form form = FORMS.get(command);
        if (form != null && actual < expected) {
            String[] fields = form.syntax.split(" ");
            if (fields.length == expected && !form.syntax.contains("[") && !form.syntax.contains("|")) {
                help = "Missing trailing field(s) if earlier fields are correct: "
                    + String.join(", ", java.util.Arrays.copyOfRange(fields, actual, expected)) + ". " + help;
            }
        }
        return new PatDiagnostic(language, line, language + "-E001",
            label + " requires " + (expected-prefix) + " argument(s), but " + Math.max(0,actual-prefix) + " were provided."
                + (actual<expected ? " Missing " + (expected-actual) + " value(s)." : " Remove " + (actual-expected) + " extra value(s)."),
            String.join(" ", tokens), help);
    }

    static PatDiagnostic unknown(String language, int line, String[] tokens, List<String> commands, String context) {
        String command = tokens[0];
        String nearest = null;
        int best = 3;
        for (String candidate : commands) {
            int distance = distance(command, candidate);
            if (distance < best) { best = distance; nearest = candidate; }
        }
        String help = nearest == null ? "Available " + context + " commands: " + String.join(", ", commands) + "."
            : "Did you mean '" + nearest + "'? " + syntax(nearest);
        return new PatDiagnostic(language,line,language+"-E002", "unknown command '" + command + "' in " + context + ".", String.join(" ",tokens),help);
    }

    private static int distance(String a, String b) {
        if (Math.abs(a.length()-b.length()) > 2) return 3;
        int[] row = new int[b.length()+1];
        for(int j=0;j<row.length;j++)row[j]=j;
        for(int i=1;i<=a.length();i++){
            int previous=row[0];row[0]=i;
            for(int j=1;j<row.length;j++){
                int old=row[j];row[j]=Math.min(Math.min(row[j]+1,row[j-1]+1),previous+(a.charAt(i-1)==b.charAt(j-1)?0:1));previous=old;
            }
        }
        return row[b.length()];
    }

    static PatDiagnostic eof(String language, int line, String[] opening, String expected) {
        return new PatDiagnostic(language,line,language+"-E003","unexpected end of file. " + expected,
            String.join(" ",opening),"Complete the declaration or close the open block with 'end' as appropriate.");
    }

    static PatDiagnostic error(String language, int line, String[] tokens, String detail) {
        String command=tokens.length==0?"":tokens[0];
        String code="E004", help=syntax(command);
        if(detail.startsWith("expected pat ") || detail.equals("expected patm 1")) {
            code="E012";
            if(language.equals("PATM"))help="Start the model with patm 1 or patm 2.";
            else help="Start the texture with pat 1, pat 2, pat 3 or pat 4.";
        } else if(detail.startsWith("expected size")) {
            code="E013"; help=syntax("size");
        } else if(detail.startsWith("expected integer:")) {
            code="E005"; help="Use a whole number in the signed 32-bit range (no fractional part). "+help;
        } else if(detail.contains("expression") || detail.contains("integer overflow") || detail.contains("/ by zero") || detail.contains("integer variable")) {
            code="E005";
            help="Use integer expressions without spaces, e.g. x+1 or clamp(x,0,255). Check parentheses, declared variables and function arguments. Division by zero and integer overflow are not allowed.";
            if (detail.contains("unknown function")) help="Supported functions: abs(n), min(a,b), max(a,b), clamp(n,min,max), mod(n,d). Check the name and argument count.";
            else if (detail.contains("unknown variable")) help="Declare the variable with let, pass it as a template argument, or use a loop variable. Built-ins: w, h, t, frames.";
            else if (detail.contains("/ by zero")) { detail="Division or remainder by zero."; help="Make sure the divisor is nonzero for every executed frame."; }
        } else if(language.equals("PAT") && (detail.contains("color") || detail.contains("#RRGGBB") || detail.contains("RGB(A)"))) {
            code="E006";
            help="Use #RRGGBB, #RRGGBBAA, none, or a declared palette name. In PAT 2 and 3, rgb(R,G,B) and rgba(R,G,B,A) accept expressions; each channel must be 0..255.";
        } else if(detail.contains("bounds") || detail.contains("matrix dimensions") || detail.contains("matrix row") || detail.contains("image size")) {
            code="E007";
            if(detail.contains("image size")) help="Use positive dimensions up to 4096 per side and 4194304 total pixels (including animation frames). Example: size 16 16.";
            else if(detail.contains("matrix")) help="The matrix must fit the canvas, with exactly WIDTH pixels per row and HEIGHT rows, followed by end.";
            else help="Coordinates start at (0,0). X must be 0..WIDTH-1 and Y must be 0..HEIGHT-1.";
        } else if(detail.contains("duplicate") || detail.contains("reserved") || detail.contains("unknown template") || detail.contains("template arity")) {
            code="E008";
            help=detail.contains("template")?"Declare the template once before using it, and pass one expression per parameter.":"Use a unique, valid name or remove the repeated declaration.";
        } else if(detail.contains("limit") || detail.contains("work budget") || detail.contains("loop count") || detail.contains("negative repeat")) {
            code="E009";
            help="Reduce the size or number of frames, iterations, nested blocks or drawing operations. PAT limits resource use to keep game loading safe.";
        } else if(detail.contains("unexpected block terminator")) {
            code="E003"; help="Remove the unmatched end/else, or add the missing opening block. else is valid only inside if.";
        } else if(detail.contains("animation") || detail.equals("expected interpolate")) {
            code="E010";
            help="Use animation FRAMES TICKS [interpolate]: 1..256 frames and at least 1 tick per frame. Example: animation 4 2 interpolate.";
        } else if(language.equals("PATM")) {
            code="E011";
            if(detail.contains("namespace")||detail.contains("resource ID")||detail.contains("invalid path"))help="Use a lowercase Minecraft resource ID namespace:path, e.g. sample:block/steel.";
            else if(detail.contains("decimal")||detail.contains("number out of range"))help="Use a decimal number within the permitted range for this field: model coordinates -16..32, UV 0..16, element angles -45..45.";
            else if(detail.contains("angle")||detail.contains("rotation"))help="Element rotations use x, y or z and an angle of -45, -22.5, 0, 22.5 or 45 degrees. Face UV rotation uses 0, 90, 180 or 270 degrees.";
            else if(detail.contains("Light level"))help="Block light and sky light must each be integers from 0 through 15. Example: light 15 15.";
            else if(detail.contains("face direction"))help="Choose north, south, west, east, up or down.";
            else if(detail.contains("from must"))help="The first corner must not exceed the second on any axis. Example: element 0 0 0 16 16 16.";
            else if(detail.contains("no faces"))help="Add at least one face, e.g. faces #steel, before end.";
            else if(detail.contains("alias"))help="Declare a texture alias, e.g. texture steel sample:block/steel, and reference it as #steel.";
            else if(detail.contains("true/false"))help="Use exactly true or false. "+help;
            else if(detail.contains("requires a parent"))help="Add a parent namespace:path or at least one element block with faces.";
        }
        if (help.isBlank()) help = "Check this declaration against the " + language + " language reference.";
        return new PatDiagnostic(language,line,language+"-"+code,detail,String.join(" ",tokens),help);
    }
}
