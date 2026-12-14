package pat;

import java.util.*;

/** A bounded, non-recursive family of sibling resource IDs. Expressions never control paths. */
final class PatVariants {
    private PatVariants() {}
    static long estimatedBytes(PatSource.Expanded source) {
        return 2L*source.text().length()+48L*source.origins().size();
    }

    record Entry(PatAssets.Key key, String id, String material, int firstLine) {
        String render(String text) {
            int offset = 0;
            for (int i = 0; i < firstLine; i++) offset = text.indexOf('\n', offset) + 1;
            return "\n".repeat(firstLine) + text.substring(offset)
                    .replace("@id@", id).replace("@material@", material);
        }
    }

    static List<Entry> parse(String namespace, String folder, String relative, String text) {
        String target = switch (folder) {
            case "pat", "textures" -> "textures";
            case "models", "blockstates" -> folder;
            default -> throw new IllegalArgumentException("Place .patv under textures, models or blockstates");
        };
        String prefix = target + "/" + relative.substring(0, relative.lastIndexOf('/') + 1);
        String suffix = target.equals("textures") ? ".png" : ".json";
        var entries = new LinkedHashMap<String,String>();
        boolean header = false;
        int line = 0;
        for (String raw : (Iterable<String>)text.lines()::iterator) {
            line++;
            String clean = raw.split("//",2)[0].strip();
            if (clean.isEmpty()) continue;
            String[] a = clean.split("\\s+");
            if (!header) {
                if (!List.of(a).equals(List.of("variants","1"))) throw error(line,"Expected variants 1");
                header = true;
            } else if (clean.equals("source")) {
                if (entries.isEmpty()) throw error(line,"Declare at least one variant before source");
                if ((long)text.length()*entries.size() > 8_388_608) throw error(line,"Split this family into smaller files");
                var result = new ArrayList<Entry>();
                for (var row : entries.entrySet()) {
                    var key = new PatAssets.Key(namespace, prefix + row.getKey() + suffix);
                    result.add(new Entry(key, row.getKey(), row.getValue(), line));
                }
                return List.copyOf(result);
            } else {
                if (a.length != 3 || !a[0].equals("variant") || !a[1].matches("[a-z0-9_][a-z0-9_-]{0,63}")
                        || !a[2].matches("[a-zA-Z0-9_]{1,64}"))
                    throw error(line,"Expected variant lowercase_id Material, or source");
                if (entries.putIfAbsent(a[1],a[2]) != null) throw error(line,"Duplicate variant " + a[1]);
                if (entries.size()>64) throw error(line,"At most 64 variants per family");
            }
        }
        throw error(Math.max(1,line),"Missing source followed by a PAT, PATM or PATC program");
    }

    private static IllegalArgumentException error(int line, String message) {
        return new IllegalArgumentException("PAT line " + line + ": " + message);
    }
}
