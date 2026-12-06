package com.carbot.app.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Pakistan vehicle list, searchable per vehicle kind. A search only ever returns vehicles of the
 * kind the user picked (a bike search never shows cars), and works from the very first letter.
 */
public final class VehicleCatalog {
    private final Map<VehicleKind, List<VehicleSpec>> byKind = new EnumMap<>(VehicleKind.class);
    private final Map<VehicleSpec, String[]> tokens = new HashMap<>();
    private final Map<VehicleSpec, String> flat = new HashMap<>();
    private final int size;

    private VehicleCatalog(List<VehicleSpec> specs) {
        for (VehicleKind k : VehicleKind.values()) byKind.put(k, new ArrayList<>());
        for (VehicleSpec s : specs) {
            if (s != null && s.kind != null) {
                List<VehicleSpec> list = byKind.get(s.kind);
                if (list != null) {
                    list.add(s);
                }
                String text = (s.brand + " " + s.model).toLowerCase(Locale.ROOT);
                flat.put(s, text);
                tokens.put(s, tokenize(text));
            }
        }
        this.size = specs.size();
    }

    /** Parses vehicles.csv (columns: kind,brand,model,engine_cc,fuel,power_hp,clearance_mm,body,payload_kg,origin,confidence). */
    public static VehicleCatalog parse(String csv) {
        List<String[]> rows = CsvReader.parse(csv);
        List<VehicleSpec> out = new ArrayList<>();
        if (rows.isEmpty()) return new VehicleCatalog(out);
        Map<String, Integer> col = new HashMap<>();
        String[] header = rows.get(0);
        for (int i = 0; i < header.length; i++) col.put(header[i].trim().toLowerCase(Locale.ROOT), i);
        for (int r = 1; r < rows.size(); r++) {
            String[] f = rows.get(r);
            VehicleKind kind = VehicleKind.fromName(get(f, col, "kind"));
            String brand = clean(get(f, col, "brand"));
            String model = clean(get(f, col, "model"));
            if (kind == null || brand.isEmpty() || model.isEmpty()) continue;       // malformed row: skip
            out.add(new VehicleSpec(kind, brand, model, toInt(get(f, col, "engine_cc")),
                    clean(get(f, col, "fuel")), toInt(get(f, col, "power_hp")),
                    toInt(get(f, col, "clearance_mm")), clean(get(f, col, "body")),
                    toInt(get(f, col, "payload_kg")), clean(get(f, col, "origin")),
                    clean(get(f, col, "confidence"))));
        }
        return new VehicleCatalog(out);
    }

    public int size() {
        return size;
    }

    public List<VehicleSpec> all(VehicleKind kind) {
        if (kind == null) return Collections.emptyList();
        List<VehicleSpec> list = byKind.get(kind);
        return list != null ? Collections.unmodifiableList(list) : Collections.emptyList();
    }

    /** Exact lookup used when restoring a saved choice; also confirms the vehicle belongs to that kind. */
    public VehicleSpec find(VehicleKind kind, String brand, String model) {
        if (kind == null || brand == null || model == null) return null;
        List<VehicleSpec> list = byKind.get(kind);
        if (list == null) return null;
        for (VehicleSpec s : list) {
            if (s.brand != null && s.brand.equalsIgnoreCase(brand) && s.model != null && s.model.equalsIgnoreCase(model)) return s;
        }
        return null;
    }

    /**
     * Suggestions for what the user has typed so far. Every query word must match the start of a brand
     * or model word (or appear inside the name); the best matches come first: whole-name prefix,
     * brand prefix, locally assembled vehicles, then better-documented rows. An empty query returns the
     * most common (locally assembled) vehicles so the list is never empty.
     */
    public List<VehicleSpec> search(VehicleKind kind, String query, int limit) {
        if (kind == null) return Collections.emptyList();
        List<VehicleSpec> pool = byKind.get(kind);
        if (pool == null) return Collections.emptyList();
        String[] q = tokenize(query == null ? "" : query.toLowerCase(Locale.ROOT));
        String joined = String.join(" ", q);
        List<Scored> hits = new ArrayList<>();
        for (VehicleSpec s : pool) {
            double score = base(s);
            if (q.length > 0) {
                double m = match(s, q, joined);
                if (m < 0) continue;
                score += m;
            }
            hits.add(new Scored(s, score));
        }
        hits.sort((a, b) -> {
            int c = Double.compare(b.score, a.score);
            if (c != 0) return c;
            c = a.spec.brand.compareToIgnoreCase(b.spec.brand);
            return c != 0 ? c : a.spec.model.compareToIgnoreCase(b.spec.model);
        });
        List<VehicleSpec> out = new ArrayList<>();
        for (int i = 0; i < hits.size() && out.size() < limit; i++) out.add(hits.get(i).spec);
        return out;
    }

    private double match(VehicleSpec s, String[] q, String joined) {
        String[] words = tokens.get(s);
        String text = flat.get(s);
        if (words == null || text == null) return -1;
        double score = 0;
        for (String t : q) {
            double best = -1;
            for (int i = 0; i < words.length; i++) {
                if (words[i] != null && words[i].startsWith(t)) {
                    best = Math.max(best, i == 0 ? 3 : 2);
                }
            }
            if (best < 0 && t.length() >= 2 && text.contains(t)) best = 1;
            if (best < 0) return -1;
            score += best;
        }
        if (text.startsWith(joined)) score += 5;
        else if (s.brand != null && s.brand.toLowerCase(Locale.ROOT).startsWith(joined)) score += 4;
        return score;
    }

    private static double base(VehicleSpec s) {
        double b = 0;
        if (s.isLocallyAssembled()) b += 1.5;
        else if ("Local/Imported".equalsIgnoreCase(s.origin)) b += 0.7;
        if ("medium".equalsIgnoreCase(s.confidence)) b += 0.5;
        return b;
    }

    static String[] tokenize(String s) {
        String[] raw = s.split("[^\\p{L}\\p{Nd}]+");
        List<String> out = new ArrayList<>();
        for (String r : raw) if (!r.isEmpty()) out.add(r);
        return out.toArray(new String[0]);
    }

    private static String get(String[] f, Map<String, Integer> col, String name) {
        Integer i = col.get(name);
        return i == null || i >= f.length ? "" : f[i];
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ");
    }

    private static int toInt(String s) {
        try {
            return (int) Math.round(Double.parseDouble(s.trim()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static final class Scored {
        final VehicleSpec spec;
        final double score;

        Scored(VehicleSpec spec, double score) {
            this.spec = spec;
            this.score = score;
        }
    }
}
