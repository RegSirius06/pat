package pat;

import java.util.*;
import pat.PatModel.Line;

/** PATM 2 resolves named geometry before the normal cuboid compiler runs.
 * Lines retain the original expanded source numbers, including inherited faces.
 */
final class PatGeometry {
    private record Edit(Line line, String slot, boolean override, List<Line> body) {}
    private record Model(Line header, String parent, List<Edit> edits) {}
    private record Flat(int depth, Map<String,List<Line>> slots) {}
    private final Map<String,Model> models = new LinkedHashMap<>();
    private final Map<String,Flat> resolved = new HashMap<>();
    private final Set<String> visiting = new HashSet<>();
    private final List<Line> lines;
    private List<Line> exported;
    static List<Line> flatten(List<Line> lines) {
        var g=new PatGeometry(lines);
        g.read(false,null);
        return g.exported;
    }
    private int index = 1;
    private int remaining = 200_000;

    private PatGeometry(List<Line> lines) { this.lines = lines; }

    static String compile(List<Line> lines, boolean library, List<PatCollision.Box> boxes) {
        return new PatGeometry(lines).read(library,boxes);
    }

    private static String name(Line l, String value) {
        if (!value.matches("[A-Za-z_][A-Za-z_0-9]{0,63}"))
            throw l.error("Invalid model or element name '" + value + "'. Use letters, digits and underscores.");
        return value;
    }

    private String read(boolean library, List<PatCollision.Box> boxes) {
        Line export = null;
        while (index < lines.size()) {
            Line l = lines.get(index++);
            String[] a = l.a();
            switch (a[0]) {
                case "patlib" -> {
                    if (!List.of(a).equals(List.of("patlib","geometry"))) throw l.error("Expected patlib geometry");
                }
                case "model" -> {
                    if (a.length != 2 && !(a.length == 4 && a[2].equals("extends")))
                        throw l.error("Expected model NAME [extends BASE]");
                    if (models.size() >= 128) throw l.error("Model limit is 128");
                    String id = name(l,a[1]);
                    if (models.containsKey(id)) throw l.error("Duplicate model " + id);
                    models.put(id,new Model(l, a.length == 4 ? name(l,a[3]) : null, edits(l)));
                }
                case "export" -> {
                    l.count(2);
                    if (library || export != null) throw l.error("Use exactly one export NAME in the .patm file");
                    export = l;
                }
                default -> throw l.error("Expected model NAME [extends BASE] or export NAME");
            }
        }
        if (models.isEmpty()) throw lines.getFirst().error("Declare at least one model NAME ... end");
        if (!library && (export == null || !models.containsKey(export.a()[1])))
            throw (export == null ? lines.getFirst() : export).error("Export one declared model with export NAME");
        String output = "";
        // Validate every declaration, including unused parents and overridden elements.
        for (String id : models.keySet()) {
            var flat = resolve(id);
            var body = new ArrayList<Line>();
            body.add(new Line(models.get(id).header.number(), new String[]{"patm","1"}));
            flat.slots.values().forEach(body::addAll);
            String json = PatModel.compileFlat(body,export != null && id.equals(export.a()[1]) ? boxes : null);
            validateAliases(body);
            if (export != null && id.equals(export.a()[1])) {output = json;exported=body;}
        }
        return output;
    }

    private List<Edit> edits(Line opening) {
        var edits = new ArrayList<Edit>();
        var seen = new HashSet<String>();
        while (index < lines.size()) {
            Line l = lines.get(index++);
            String[] a = l.a();
            if (a[0].equals("end")) { l.count(1); return edits; }
            boolean override = a[0].equals("override");
            if (override) {
                if (a.length < 2) throw l.error("Expected override element NAME ... or override texture ALIAS ID");
                a = Arrays.copyOfRange(a,1,a.length);
            }
            String slot;
            var body = new ArrayList<Line>();
            switch (a[0]) {
                case "remove" -> {
                    if (override || a.length != 3 || !a[1].equals("element"))
                        throw l.error("Expected remove element NAME");
                    slot = "element " + name(l,a[2]);
                    override = true;
                }
                case "element" -> {
                    if (a.length != 8) throw l.error("Expected element NAME X0 Y0 Z0 X1 Y1 Z1");
                    slot = "element " + name(l,a[1]);
                    String[] coords = Arrays.copyOfRange(a,1,8);
                    coords[0] = "element";
                    body.add(new Line(l.number(),coords));
                    while (true) {
                        if (index == lines.size()) throw l.error("Missing end for " + slot);
                        Line child = lines.get(index++);
                        body.add(child);
                        if (child.a()[0].equals("end")) break;
                    }
                }
                case "texture", "parent", "render_type", "ambientocclusion" -> {
                    if (a[0].equals("texture") && a.length != 3) throw l.error("Expected texture ALIAS ID");
                    slot = a[0].equals("texture") ? "texture " + a[1] : a[0];
                    body.add(new Line(l.number(),a));
                }
                default -> throw l.error("Unknown property in model. Use texture, element, override or remove element.");
            }
            if (!seen.add(slot)) throw l.error("Duplicate edit of " + slot);
            edits.add(new Edit(l,slot,override,body));
        }
        throw opening.error("Missing end for model " + opening.a()[1]);
    }

    private Flat resolve(String id) {
        if (resolved.containsKey(id)) return resolved.get(id);
        Model m = models.get(id);
        if (!visiting.add(id)) throw m.header.error("Cyclic geometry inheritance at " + id);
        var slots = new LinkedHashMap<String,List<Line>>();
        int depth = 1;
        if (m.parent != null) {
            if (!models.containsKey(m.parent)) throw m.header.error("Unknown base model " + m.parent);
            Flat base = resolve(m.parent);
            if ((depth += base.depth) > PatLimits.MAX_DEPTH) throw m.header.error("Geometry inheritance exceeds 32 levels");
            slots.putAll(base.slots);
        }
        for (Edit edit : m.edits) {
            if (slots.containsKey(edit.slot) != edit.override)
                throw edit.line.error(edit.override ? "No inherited " + edit.slot : "Use override " + edit.slot + " to replace the inherited definition");
            if (edit.body.isEmpty()) slots.remove(edit.slot);
            else slots.put(edit.slot,edit.body);
        }
        for (var body : slots.values()) {
            remaining -= body.size();
            if (remaining < 0) throw m.header.error("Expanded geometry exceeds 200000 lines");
        }
        visiting.remove(id);
        var flat = new Flat(depth,slots);
        resolved.put(id,flat);
        return flat;
    }

    private static void validateAliases(List<Line> lines) {
        Map<String,String> aliases = new HashMap<>();
        for (Line l : lines) if (l.a()[0].equals("texture")) aliases.put("#"+l.a()[1],l.a()[2]);
        var checked = new HashSet<String>();
        for (Line l : lines) {
            String ref = switch(l.a()[0]) {
                case "texture", "face" -> l.a()[2];
                case "faces" -> l.a()[1];
                default -> "";
            };
            var chain = new HashSet<String>();
            while (ref.startsWith("#") && !checked.contains(ref)) {
                if (!chain.add(ref)) throw l.error("Cyclic texture alias " + ref);
                if (!aliases.containsKey(ref)) throw l.error("Unknown texture alias " + ref);
                ref = aliases.get(ref);
            }
            checked.addAll(chain);
        }
    }
}
