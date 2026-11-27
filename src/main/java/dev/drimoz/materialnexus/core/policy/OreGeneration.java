package dev.drimoz.materialnexus.core.policy;

import dev.drimoz.materialnexus.core.domain.MaterialId;

import java.util.HashMap;
import java.util.Map;

/**
 * ADR-026: what ore generation does once a material's ore is applied. {@code global.json}
 * {@code "ore_generation": {"*": "replace", "zinc": "remove"}}: {@code *} for every material, a material id for one.
 */
public record OreGeneration(Mode fallback, Map<MaterialId, Mode> materials) {
    public enum Mode {
        KEEP, REPLACE, REMOVE;

        public String key() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public static final String ALL = "*";
    public static final OreGeneration NONE = new OreGeneration(Mode.KEEP, Map.of());

    public OreGeneration {
        materials = Map.copyOf(materials);
    }

    public Mode mode(MaterialId material) { return materials.getOrDefault(material, fallback); }

    /** From the raw field; an unknown key or mode fails loudly, like every policy field. */
    public static OreGeneration parse(Map<String, String> raw, String file) {
        Mode fallback = Mode.KEEP;
        Map<MaterialId, Mode> materials = new HashMap<>();
        for (var e : raw.entrySet()) {
            Mode mode = java.util.Arrays.stream(Mode.values()).filter(m -> m.key().equals(e.getValue())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Invalid policy file " + file + ": ore_generation." + e.getKey()
                            + " must be \"keep\", \"replace\" or \"remove\""));
            if (e.getKey().equals(ALL)) {
                fallback = mode;
                continue;
            }
            MaterialId material = MaterialId.read(e.getKey()).result().orElseThrow(() -> new IllegalArgumentException(
                    "Invalid policy file " + file + ": bad ore_generation material '" + e.getKey() + "'"));
            materials.put(material, mode);
        }
        return new OreGeneration(fallback, materials);
    }
}
