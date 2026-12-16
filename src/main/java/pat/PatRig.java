package pat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import pat.PatMotion.*;
import pat.PatTransform.*;

/** Immutable, validated scene definition. Parse once, evaluate with caller-owned visual state. */
public final class PatRig {
    private static final int MAX_INPUTS = 128;
    private static final int MAX_CHANNELS = 32;
    private static final int MAX_HIERARCHY_DEPTH = 24;
    private static final double MAX_NUMBER = 1_000_000;
    private final Rig rig;
    private final Map<String, PatAssets.Key> models;
    private final Map<String, Double> defaults;
    private final Map<String, List<Channel>> channels;

    public enum Layer { SOLID, CUTOUT, TRANSLUCENT }
    public enum ItemContext { FIXED, GROUND, GUI, NONE, FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND,
        THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND, HEAD }
    record Calculation(String name, PatRigFormula formula, boolean integral, int line) {}
    record Style(Layer layer, PatRigFormula visible, PatRigFormula tint, PatRigFormula emission) {}
    final List<Calculation> calculations;
    final Map<String, Style> styles;
    private final Map<String, ItemContext> slots;

    /** Named item attachment points. Their transforms appear in the same hierarchy as models. */
    public Map<String, ItemContext> slots() { return slots; }

    private enum Kind { ROTATE, TRANSLATE, SCALE }
    private record Channel(Kind kind, Vec3 axis, String clock, Track track, int line) {}

    private PatRig(Rig rig, Map<String, PatAssets.Key> models, Map<String, Double> defaults,
                   Map<String, List<Channel>> channels) {
        this(rig, models, defaults, channels, List.of(), Map.of(), Map.of());
    }

    private PatRig(Rig rig, Map<String, PatAssets.Key> models, Map<String, Double> defaults,
                   Map<String, List<Channel>> channels, List<Calculation> calculations,
                   Map<String, Style> styles, Map<String, ItemContext> slots) {
        this.calculations = List.copyOf(calculations);
        this.styles = Map.copyOf(styles);
        this.slots = Map.copyOf(slots);
        this.rig = rig;
        this.models = Collections.unmodifiableMap(new LinkedHashMap<>(models));
        this.defaults = Collections.unmodifiableMap(new LinkedHashMap<>(defaults));
        this.channels = Map.copyOf(channels);
    }

    /** Common single-part presets used by the Java API. */
    static PatRig spin(PatAssets.Key model, Vec3 axis, Vec3 pivot, double periodTicks) {
        PatTransform.requireFinite(periodTicks);
        if(periodTicks<=0)throw new IllegalArgumentException("Rotation period must be positive (in ticks)");
        return preset(model,pivot,new Channel(Kind.ROTATE,axis.normalized(),"time",
                new Track(List.of(new Key(0,0,Interpolation.LINEAR),new Key(periodTicks,360,Interpolation.LINEAR)),Playback.LOOP),0),Map.of());
    }
    static PatRig slide(PatAssets.Key model, Vec3 direction, double distance) {
        PatTransform.requireFinite(distance);
        return preset(model,Vec3.ZERO,new Channel(Kind.TRANSLATE,direction.normalized(),"progress",
                new Track(List.of(new Key(0,0,Interpolation.LINEAR),new Key(1,distance,Interpolation.LINEAR)),Playback.CLAMP),0),Map.of("progress",0.0));
    }
    private static PatRig preset(PatAssets.Key model,Vec3 pivot,Channel channel,Map<String,Double> defaults) {
        Objects.requireNonNull(model,"model");
        if(model.path().startsWith("models/")||model.path().endsWith(".json")||model.path().endsWith(".patm"))
            throw new IllegalArgumentException("Use a standalone model ID without models/ or file extension");
        var part=new Part("body",null,Affine.IDENTITY,pivot);
        return new PatRig(new Rig(List.of(part)),Map.of("body",model),defaults,Map.of("body",List.of(channel)));
    }

    public Rig rig() { return rig; }
    /** Part name -> vanilla standalone model ID (no models/ prefix or file extension). */
    public Map<String, PatAssets.Key> models() { return models; }
    public Map<String, Double> inputs() { return defaults; }

    /** time is the animation clock in ticks. Named inputs are caller-provided scalar clocks.
     * A progress input may sample a track with keys 0..1; no world access is involved.
     */
    public Map<String, Affine> evaluate(Affine root, double time, Map<String, Double> inputs) {
        PatTransform.requireFinite(time);
        Objects.requireNonNull(inputs, "inputs");
        for (var entry : inputs.entrySet()) {
            if (!defaults.containsKey(entry.getKey())) throw new IllegalArgumentException("Unknown rig input: " + entry.getKey());
            if (entry.getValue() == null || !Double.isFinite(entry.getValue())) {
                throw new IllegalArgumentException("Rig input must be finite: " + entry.getKey());
            }
        }
        if (!calculations.isEmpty()) {
            var values = new HashMap<>(defaults);
            values.putAll(inputs);
            values.put("time", time);
            for (var c : calculations) {
                if (c.integral()) throw new IllegalStateException("Use PatApi.visual(rig) for integral clocks");
                values.put(c.name(), c.formula().value(values));
            }
            return transforms(root, time, values);
        }
        return transforms(root, time, inputs);
    }

    Map<String, Affine> transforms(Affine root, double time, Map<String, Double> inputs) {
        Map<String, Pose> poses = new HashMap<>();
        for (Part part : rig.parts()) {
            List<Channel> active = channels.get(part.name());
            if (active.isEmpty()) continue;
            Vec3 position = Vec3.ZERO;
            Vec3 scale = Vec3.ONE;
            List<Rotation> rotations = new ArrayList<>();
            for (Channel channel : active) {
                double clock = channel.clock.equals("time") ? time : inputs.getOrDefault(channel.clock, defaults.get(channel.clock));
                double v = channel.track.sample(clock);
                switch (channel.kind) {
                    case ROTATE -> rotations.add(new Rotation(channel.axis, v));
                    case TRANSLATE -> position = position.add(channel.axis.times(v));
                    case SCALE -> scale = new Vec3(channel.axis.x() == 1 ? v : scale.x(),
                            channel.axis.y() == 1 ? v : scale.y(), channel.axis.z() == 1 ? v : scale.z());
                }
            }
            poses.put(part.name(), new Pose(position, rotations, scale));
        }
        return rig.evaluate(root, poses);
    }

    /** The caller owns the stream. Rig files are UTF-8 and do not support filesystem includes. */
    public static PatRig read(InputStream stream) throws IOException {
        Objects.requireNonNull(stream, "stream");
        byte[] bytes = stream.readNBytes(PatLimits.SOURCE_BYTES + 1);
        if (bytes.length > PatLimits.SOURCE_BYTES) throw new IOException("PAT rig source exceeds 2 MiB");
        String text;
        try { text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString(); }
        catch (java.nio.charset.CharacterCodingException ex) { throw new IOException("Invalid UTF-8 in PAT rig; save it as UTF-8.", ex); }
        return parse(text);
    }

    public static PatRig parse(String text) {
        PatLimits.checkSource(text);
        return new Parser(text).parse();
    }

    private record Line(int number, String text, String[] words) {}
    private static final class Parser {
        private final List<Line> lines = new ArrayList<>();
        private final Map<String, Part> parts = new LinkedHashMap<>();
        private final Map<String, PatAssets.Key> models = new LinkedHashMap<>();
        private final Map<String, Double> defaults = new LinkedHashMap<>();
        private final Map<String, List<Channel>> channels = new LinkedHashMap<>();
        private final Map<String, Line> origins = new HashMap<>();
        private final List<Calculation> calculations = new ArrayList<>();
        private final Map<String, Style> styles = new HashMap<>();
        private final Map<String, ItemContext> slots = new LinkedHashMap<>();
        private final java.util.Set<String> symbols = new java.util.HashSet<>(List.of("time"));
        private boolean visual;
        private int cursor;

        Parser(String text) {
            String[] raw = text.split("\\R", -1);
            if (raw.length > PatLimits.MAX_LINES) throw new IllegalArgumentException("PAT rig line limit exceeded");
            for (int i = 0; i < raw.length; i++) {
                String clean = raw[i].split("//", 2)[0].strip();
                if (!clean.isEmpty()) lines.add(new Line(i + 1, clean, clean.split("\\s+")));
            }
        }

        PatRig parse() {
            Line header = lines.isEmpty() ? new Line(1, "", new String[0]) : next();
            visual = header.words.length==2 && header.words[0].equals("patrig") && header.words[1].equals("2");
            if (!visual && !(header.words.length == 2 && header.words[0].equals("patrig") && header.words[1].equals("1"))) {
                throw error(header, "E001", "A rig must start with 'patrig 1' or 'patrig 2'.", "Use patrig 1 on the first non-comment line.");
            }
            while (hasNext()) {
                Line line = next();
                switch (line.words[0]) {
                    case "input" -> parseInput(line);
                    case "let", "integral" -> calculate(line);
                    case "part", "item" -> parsePart(line);
                    default -> throw error(line, "E002", "Unknown rig declaration '" + line.words[0] + "'.", "Use input NAME DEFAULT or part NAME PARENT MODEL_ID.");
                }
            }
            if (parts.isEmpty()) throw error(header, "E003", "The rig has no parts.", "Add at least one part, e.g. part base root example:block/base, followed by end.");
            for (Part p : parts.values()) {
                if (p.parent() != null && !parts.containsKey(p.parent())) throw error(origins.get(p.name()), "E004", "Unknown parent '" + p.parent() + "' for part '" + p.name() + "'.", "Declare the parent part, or use root for an independent part.");
                for (Channel c : channels.get(p.name())) if (!symbols.contains(c.clock)) {
                    throw error(findLine(c.line), "E005", "Unknown animation input '" + c.clock + "'.", "Declare input " + c.clock + " 0, or use time for the game tick clock.");
                }
            }
            Rig rig;
            try { rig = new Rig(List.copyOf(parts.values())); }
            catch (IllegalArgumentException ex) { throw error(header, "E004", ex.getMessage(), "Every part must have an acyclic parent chain ending at root."); }
            Map<String, Integer> depth = new HashMap<>();
            for (Part part : rig.parts()) {
                int d = part.parent() == null ? 1 : depth.get(part.parent()) + 1;
                if (d > MAX_HIERARCHY_DEPTH) throw error(origins.get(part.name()), "E006", "Part hierarchy exceeds " + MAX_HIERARCHY_DEPTH + " levels.", "Split the rig into shallower independent assemblies.");
                depth.put(part.name(), d);
            }
            return new PatRig(rig, models, defaults, channels, calculations, styles, slots);
        }

        private void requireVisual(Line line) {
            if (!visual) throw error(line, "E002", "Visual command requires patrig 2.", "Change the file header to patrig 2.");
        }

        private PatRigFormula formula(Line line, int skip) {
            requireVisual(line);
            try {
                String expr = String.join(" ", java.util.Arrays.copyOfRange(line.words, skip, line.words.length));
                return PatRigFormula.compile(expr, symbols);
            } catch (IllegalArgumentException ex) {
                throw error(line, "E010", ex.getMessage(), "Use numeric formulas with previously declared inputs.");
            }
        }

        private void calculate(Line line) {
            requireVisual(line);
            if (line.words.length<3) throw error(line,"E001","Missing expression.","Use let NAME EXPRESSION.");
            String key = name(line,line.words[1]);
            if (symbols.contains(key) || key.equals("root")) throw duplicate(line,key);
            if (calculations.size()>=MAX_INPUTS) throw error(line,"E006","Too many calculations.","Limit formulas to 128.");
            calculations.add(new Calculation(key, formula(line,2), line.words[0].equals("integral"), line.number));
            symbols.add(key);
        }

        private void parseInput(Line line) {
            arity(line, 3, "input NAME DEFAULT", "input progress 0");
            String name = name(line, line.words[1]);
            if (name.equals("time") || name.equals("root") || symbols.contains(name)) throw error(line, "E007", "Reserved or duplicate input '" + name + "'.", "Use a unique name other than time or root.");
            if (defaults.size() == MAX_INPUTS) throw error(line, "E006", "Too many inputs.", "Use at most " + MAX_INPUTS + " named inputs.");
            defaults.put(name, visual && line.words[2].matches("#[0-9a-fA-F]{6}")
                    ? (double)Integer.parseInt(line.words[2].substring(1),16) : number(line,2));
            symbols.add(name);
        }

        private void parsePart(Line line) {
            arity(line, 4, "part NAME PARENT MODEL_ID", "part shaft base example:block/shaft");
            String name = name(line, line.words[1]);
            if (name.equals("root") || parts.containsKey(name)) throw error(line, "E007", "Reserved or duplicate part '" + name + "'.", "Choose a unique part name other than root.");
            if (parts.size() == PatMotion.MAX_PARTS) throw error(line, "E006", "Too many parts.", "Use at most " + PatMotion.MAX_PARTS + " parts.");
            String parent = line.words[2].equals("root") ? null : name(line, line.words[2]);
            boolean item = line.words[0].equals("item");
            if (item) {
                requireVisual(line);
                try { slots.put(name,ItemContext.valueOf(line.words[3].toUpperCase(Locale.ROOT))); }
                catch (IllegalArgumentException ex) {
                    throw error(line,"E008","Invalid item context.","Use fixed, ground, gui, head, none or a hand context.");
                }
            } else models.put(name,model(line,line.words[3]));
            var fields = new java.util.HashSet<String>();
            Layer layer = Layer.SOLID;
            PatRigFormula visible = v->1, tint = v->0xffffff, emission = v->0;
            Vec3 offset = Vec3.ZERO, pivot = new Vec3(8, 8, 8);
            boolean seenOffset = false, seenPivot = false, closed = false;
            int rotations = 0;
            Vec3 scaleMask = Vec3.ZERO;
            List<Channel> partChannels = new ArrayList<>();
            while (hasNext()) {
                Line field = next();
                String command = field.words[0];
                if (command.equals("end")) { arity(field, 1, "end", "end"); closed = true; break; }
                switch (command) {
                    case "visible", "tint", "emission", "layer" -> {
                        requireVisual(field);
                        if (!fields.add(command)) throw duplicate(field, command);
                        if (item && (command.equals("tint") || command.equals("layer")))
                            throw error(field,"E008","Item materials are provided by Minecraft.","Remove tint/layer from item.");
                        switch (command) {
                            case "visible" -> visible = formula(field,1);
                            case "tint" -> tint = formula(field,1);
                            case "emission" -> emission = formula(field,1);
                            case "layer" -> {
                                arity(field,2,"layer TYPE","layer cutout");
                                try { layer=Layer.valueOf(field.words[1].toUpperCase(Locale.ROOT)); }
                                catch (IllegalArgumentException ex) {
                                    throw error(field,"E008","Unknown layer.","Choose solid, cutout or translucent.");
                                }
                            }
                        }
                    }
                    case "offset", "pivot" -> {
                        arity(field, 4, command + " X Y Z", command + " 8 0 8");
                        if (command.equals("offset")) {
                            if (seenOffset) throw duplicate(field, command);
                            seenOffset = true; offset = vector(field, 1);
                        } else {
                            if (seenPivot) throw duplicate(field, command);
                            seenPivot = true; pivot = vector(field, 1);
                        }
                    }
                    case "rotate", "translate", "scale" -> {
                        if (partChannels.size() == MAX_CHANNELS) throw error(field, "E006", "Too many channels in one part.", "Use at most " + MAX_CHANNELS + " channels per part.");
                        Channel channel = parseChannel(field);
                        if (channel.kind == Kind.ROTATE && ++rotations > PatMotion.MAX_ROTATIONS) throw error(field, "E006", "Too many rotation channels.", "Use at most " + PatMotion.MAX_ROTATIONS + " rotation channels per part.");
                        if (channel.kind == Kind.SCALE) {
                            if (scaleMask.dot(channel.axis) != 0) throw error(field, "E007", "More than one scale channel controls the same axis.", "Use at most one scale channel per axis, or use scale all by itself.");
                            scaleMask = scaleMask.add(channel.axis);
                        }
                        partChannels.add(channel);
                    }
                    default -> throw error(field, "E002", "Unknown part command '" + command + "'.", "Use offset, pivot, rotate, translate, scale or end.");
                }
            }
            if (!closed) throw error(line, "E003", "Part '" + name + "' is missing its closing end.", "Close each part and each animation channel with its own end.");
            parts.put(name, new Part(name, parent, Affine.translation(offset), pivot));
            origins.put(name, line);
            if (!fields.isEmpty()) styles.put(name, new Style(layer,visible,tint,emission));
            channels.put(name, List.copyOf(partChannels));
        }

        private Channel parseChannel(Line line) {
            Kind kind = Kind.valueOf(line.words[0].toUpperCase(Locale.ROOT));
            Vec3 axis;
            int modeIndex;
            if (kind == Kind.SCALE) {
                arity(line, 4, "scale x|y|z|all PLAYBACK CLOCK", "scale y ping_pong time");
                axis = switch (line.words[1]) {
                    case "x" -> new Vec3(1, 0, 0);
                    case "y" -> new Vec3(0, 1, 0);
                    case "z" -> new Vec3(0, 0, 1);
                    case "all" -> Vec3.ONE;
                    default -> throw error(line, "E008", "Unknown scale axis '" + line.words[1] + "'.", "Choose x, y, z or all.");
                };
                modeIndex = 2;
            } else {
                arity(line, 6, line.words[0] + " X Y Z PLAYBACK CLOCK", line.words[0] + " 0 1 0 loop time");
                axis = vector(line, 1);
                if (axis.equals(Vec3.ZERO) || (axis.x() == 0 && axis.y() == 0 && axis.z() == 0)) throw error(line, "E008", "Animation axis/direction must not be zero.", "Use a nonzero vector, for example 0 1 0 for the Y axis.");
                if (kind == Kind.ROTATE) axis = axis.normalized();
                modeIndex = 4;
            }
            Playback mode = switch (line.words[modeIndex]) {
                case "clamp" -> Playback.CLAMP;
                case "loop" -> Playback.LOOP;
                case "ping_pong" -> Playback.PING_PONG;
                default -> throw error(line, "E008", "Unknown playback mode '" + line.words[modeIndex] + "'.", "Choose clamp, loop or ping_pong.");
            };
            String clock = name(line, line.words[modeIndex + 1]);
            List<Key> keys = new ArrayList<>();
            boolean closed = false;
            while (hasNext()) {
                Line key = next();
                if (key.words[0].equals("end")) { arity(key, 1, "end", "end"); closed = true; break; }
                if (!key.words[0].equals("key")) throw error(key, "E002", "Expected a keyframe, not '" + key.words[0] + "'.", "Use key TIME VALUE step|linear|smooth, or end.");
                arity(key, 4, "key TIME VALUE INTERPOLATION", "key 20 90 linear");
                double t = number(key, 1), value = number(key, 2);
                if (keys.isEmpty() ? t != 0 : t <= keys.getLast().tick()) throw error(key, "E009", "Keyframe times must start at zero and increase strictly.", "The first key must use time 0. Each following time must be larger.");
                if (kind == Kind.SCALE && (value < 0.125 || value > 8)) throw error(key, "E009", "Scale must be between 0.125 and 8.", "Use positive, bounded scales; use separate models for extreme geometry changes.");
                if (keys.size() == PatMotion.MAX_KEYS) throw error(key, "E006", "Too many keyframes.", "Use at most " + PatMotion.MAX_KEYS + " keys per channel.");
                Interpolation interpolation = switch (key.words[3]) {
                    case "step" -> Interpolation.STEP;
                    case "linear" -> Interpolation.LINEAR;
                    case "smooth" -> Interpolation.SMOOTH;
                    default -> throw error(key, "E008", "Unknown interpolation '" + key.words[3] + "'.", "Choose step, linear or smooth.");
                };
                keys.add(new Key(t, value, interpolation));
            }
            if (!closed) throw error(line, "E003", "Animation channel is missing its closing end.", "Close the channel with end before closing the part.");
            if (keys.isEmpty()) throw error(line, "E009", "Animation channel has no keyframes.", "Add at least key 0 VALUE linear.");
            return new Channel(kind, axis, clock, new Track(keys, mode), line.number);
        }

        private static PatAssets.Key model(Line line, String id) {
            int colon = id.indexOf(':');
            try {
                if (colon < 1 || id.endsWith(".json") || id.endsWith(".patm") || id.substring(colon + 1).startsWith("models/")) throw new IllegalArgumentException();
                return new PatAssets.Key(id.substring(0, colon), id.substring(colon + 1));
            } catch (IllegalArgumentException ex) {
                throw error(line, "E008", "Invalid model ID '" + id + "'.", "Use namespace:block/name (without models/ or file extension).");
            }
        }
        private static Vec3 vector(Line line, int start) { return new Vec3(number(line, start), number(line, start + 1), number(line, start + 2)); }
        private static double number(Line line, int at) {
            String raw = line.words[at];
            try {
                if (!raw.matches("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?")) throw new NumberFormatException();
                double n = Double.parseDouble(raw);
                if (!Double.isFinite(n) || Math.abs(n) > MAX_NUMBER) throw new NumberFormatException();
                return n;
            } catch (NumberFormatException ex) {
                throw error(line, "E008", "Invalid number '" + raw + "'.", "Use a finite decimal number between -1000000 and 1000000.");
            }
        }
        private static String name(Line line, String name) {
            if (!name.matches("[a-zA-Z_][a-zA-Z0-9_]{0,63}")) throw error(line, "E008", "Invalid name '" + name + "'.", "Use 1..64 letters, digits or underscores, starting with a letter or underscore.");
            return name;
        }
        private static void arity(Line line, int count, String syntax, String example) {
            if (line.words.length != count) throw error(line, "E001", "Command '" + line.words[0] + "' requires " + (count - 1) + " argument(s), but " + (line.words.length - 1) + " were provided.", "Expected: " + syntax + ". Example: " + example);
        }
        private static PatDiagnostic duplicate(Line line, String name) { return error(line, "E007", "Duplicate " + name + " declaration.", "Declare " + name + " only once per part."); }
        private static PatDiagnostic error(Line line, String code, String detail, String help) { return PatDiagnostic.rig(line.number, code, detail, line.text, help); }
        private boolean hasNext() { return cursor < lines.size(); }
        private Line next() { return lines.get(cursor++); }
        private Line findLine(int line) { return lines.stream().filter(l -> l.number == line).findFirst().orElseThrow(); }
    }
}
