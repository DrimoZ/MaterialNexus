package dev.drimoz.materialnexus.datapack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.drimoz.materialnexus.core.domain.MaterialId;
import dev.drimoz.materialnexus.core.policy.OreGeneration;
import dev.drimoz.materialnexus.core.resolution.ResolvedMaterial;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * ADR-026: ore generation follows the applied ore. {@code replace} rewrites the worldgen feature files that place an
 * alternative ore block so they place the kept ore of the same ground (forms are split by ground, so the pair is the
 * form's own); {@code remove} takes the placed features that generate nothing but such ores out of every biome.
 * Files are read below the generated pack, so a second pass gives the same result.
 */
public final class OreFeatures {
    /** {@code target} the feature, {@code item} the alternative ore it no longer places. */
    public static final String REPLACE = "ore_feature_replace";
    /** {@code target} the placed feature taken out of every biome, {@code item} the alternative ore it generated. */
    public static final String REMOVE = "ore_feature_remove";
    /** A feature to remove that also places other blocks: left as it is. */
    public static final String LEFT = "ore_feature_left";
    /** A rewritten feature the game could not read: not written, the original stays. */
    public static final String INVALID = "ore_feature_invalid";
    /** {@code target} an alternative ore no feature file places (placed by code, or not generated): nothing to rewrite. */
    public static final String NOT_FOUND = "ore_feature_not_found";

    static final String CONFIGURED = "configured_feature";
    static final String PLACED = "placed_feature";
    static final String BIOME_MODIFIER = "data/materialnexus/neoforge/biome_modifier/ore_generation.json";

    /** One feature file as found below the generated pack; {@code folder} is {@link #CONFIGURED} or {@link #PLACED}. */
    public record Feature(String folder, ResourceLocation id, JsonObject json) { }

    /** An alternative ore and what its material's ore generation does with it; {@code keptProperties} the kept block's state properties. */
    public record Swap(ResourceLocation alternativeItem, ResourceLocation alternativeBlock, ResourceLocation keptBlock,
                       Set<String> keptProperties, OreGeneration.Mode mode) { }

    private OreFeatures() { }

    /** True for the ore forms: {@code ore}, and one per ground ({@code deepslate_ore}, {@code nether_ore}...). */
    public static boolean isOre(String form) {
        return form.equals("ore") || form.endsWith("_ore");
    }

    /** Pure part: the files and effects for these features and swaps, keyed by alternative block. */
    public static PackContent.Content plan(List<Feature> features, Map<ResourceLocation, Swap> swaps, Predicate<Feature> decodes) {
        Map<String, JsonElement> files = new TreeMap<>();
        List<PackContent.Effect> effects = new ArrayList<>();
        Set<ResourceLocation> placedSomewhere = new HashSet<>();
        Map<ResourceLocation, Set<String>> configuredNames = new HashMap<>();
        for (Feature f : features) if (f.folder().equals(CONFIGURED)) configuredNames.put(f.id(), names(f.json()));

        for (Feature f : features) {
            JsonObject json = f.json().deepCopy();
            Set<ResourceLocation> replaced = new TreeSet<>();
            replace(json, swaps, replaced);
            for (String n : names(f.json())) {
                ResourceLocation id = ResourceLocation.tryParse(n);
                if (id != null && swaps.containsKey(id)) placedSomewhere.add(id);
            }
            if (replaced.isEmpty()) continue;
            boolean valid = decodes.test(new Feature(f.folder(), f.id(), json));
            if (valid) files.put(path(f), json);
            for (ResourceLocation block : replaced) effects.add(new PackContent.Effect(valid ? REPLACE : INVALID, f.id(), swaps.get(block).alternativeItem()));
        }

        JsonArray removed = new JsonArray();
        for (Feature f : features) {
            if (!f.folder().equals(PLACED)) continue;
            JsonElement inner = f.json().get("feature");
            Set<String> placed = inner != null && inner.isJsonPrimitive()
                    ? configuredNames.getOrDefault(ResourceLocation.tryParse(inner.getAsString()), Set.of())
                    : names(f.json());
            List<Swap> toRemove = new ArrayList<>();
            for (String n : placed) {
                Swap s = swaps.get(ResourceLocation.tryParse(n));
                if (s != null && s.mode() == OreGeneration.Mode.REMOVE) toRemove.add(s);
            }
            if (toRemove.isEmpty()) continue;
            boolean only = toRemove.size() == placed.size();
            if (only) removed.add(f.id().toString());
            for (Swap s : toRemove) effects.add(new PackContent.Effect(only ? REMOVE : LEFT, f.id(), s.alternativeItem()));
        }
        if (!removed.isEmpty()) {
            JsonObject any = new JsonObject();
            any.addProperty("type", "neoforge:any");
            JsonObject modifier = new JsonObject();
            modifier.addProperty("type", "neoforge:remove_features");
            modifier.add("biomes", any);
            modifier.add("features", removed);
            files.put(BIOME_MODIFIER, modifier);
        }

        for (Swap s : swaps.values()) {
            if (!placedSomewhere.contains(s.alternativeBlock())) effects.add(new PackContent.Effect(NOT_FOUND, s.alternativeItem(), s.alternativeItem()));
        }
        return new PackContent.Content(files, List.copyOf(effects));
    }

    /** Block state {@code Name}s anywhere in the file: what it places, and what it matches. */
    private static Set<String> names(JsonElement element) {
        Set<String> out = new TreeSet<>();
        collect(element, out);
        return out;
    }

    private static void collect(JsonElement element, Set<String> out) {
        if (element.isJsonArray()) {
            element.getAsJsonArray().forEach(e -> collect(e, out));
        } else if (element.isJsonObject()) {
            JsonObject o = element.getAsJsonObject();
            if (o.get("Name") instanceof com.google.gson.JsonPrimitive p && p.isString()) out.add(p.getAsString());
            o.entrySet().forEach(e -> collect(e.getValue(), out));
        }
    }

    /** Every block state of a {@code replace} swap becomes the kept block, keeping only the properties that block has. */
    private static void replace(JsonElement element, Map<ResourceLocation, Swap> swaps, Set<ResourceLocation> replaced) {
        if (element.isJsonArray()) {
            element.getAsJsonArray().forEach(e -> replace(e, swaps, replaced));
            return;
        }
        if (!element.isJsonObject()) return;
        JsonObject o = element.getAsJsonObject();
        if (o.get("Name") instanceof com.google.gson.JsonPrimitive p && p.isString()) {
            ResourceLocation block = ResourceLocation.tryParse(p.getAsString());
            Swap swap = block == null ? null : swaps.get(block);
            if (swap != null && swap.mode() == OreGeneration.Mode.REPLACE) {
                o.addProperty("Name", swap.keptBlock().toString());
                if (o.get("Properties") instanceof JsonObject props) {
                    props.keySet().removeIf(k -> !swap.keptProperties().contains(k));
                    if (props.size() == 0) o.remove("Properties");
                }
                replaced.add(block);
            }
        }
        o.entrySet().forEach(e -> replace(e.getValue(), swaps, replaced));
    }

    private static String path(Feature f) {
        return "data/" + f.id().getNamespace() + "/worldgen/" + f.folder() + "/" + f.id().getPath() + ".json";
    }

    /**
     * A generated feature naming a block this game does not have, or a biome modifier naming a feature of a mod that is not
     * loaded, stops the world from loading (the kept ore's mod removed after Apply, a pack written by another version).
     * Before the pack is read, such a feature file is deleted, so the pack's own feature applies again, and the biome
     * modifier keeps only the features it can still name. Returns the pack paths changed.
     */
    public static List<String> pruneStale(java.nio.file.Path pack, Predicate<ResourceLocation> blockExists, Predicate<String> namespaceLoaded) {
        List<String> changed = new ArrayList<>();
        java.nio.file.Path data = pack.resolve("data");
        if (!java.nio.file.Files.isDirectory(data)) return changed;
        try (var walk = java.nio.file.Files.walk(data)) {
            for (var file : walk.filter(p -> p.toString().endsWith(".json")).toList()) {
                String rel = pack.relativize(file).toString().replace('\\', '/');
                boolean feature = rel.contains("/worldgen/" + CONFIGURED + "/") || rel.contains("/worldgen/" + PLACED + "/");
                if (!feature && !rel.equals(BIOME_MODIFIER)) continue;
                JsonObject json = JsonParser.parseString(java.nio.file.Files.readString(file)).getAsJsonObject();
                if (feature) {
                    if (names(json).stream().map(ResourceLocation::tryParse).allMatch(id -> id != null && blockExists.test(id))) continue;
                    java.nio.file.Files.delete(file);
                    changed.add(rel);
                    continue;
                }
                JsonArray kept = new JsonArray();
                json.getAsJsonArray("features").forEach(f -> {
                    ResourceLocation id = ResourceLocation.tryParse(f.getAsString());
                    if (id != null && namespaceLoaded.test(id.getNamespace())) kept.add(f);
                });
                if (kept.size() == json.getAsJsonArray("features").size()) continue;
                if (kept.isEmpty()) java.nio.file.Files.delete(file);
                else {
                    json.add("features", kept);
                    java.nio.file.Files.writeString(file, json.toString());
                }
                changed.add(rel);
            }
        } catch (java.io.IOException | RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(OreFeatures.class).error("Could not check the generated ore features in {}", pack, e);
        }
        return changed;
    }

    // ---- server side ----------------------------------------------------------------------------------------

    /** The ore swaps of the applied forms whose material does not keep its generation, keyed by alternative block. */
    public static Map<ResourceLocation, Swap> swaps(SortedMap<MaterialId, ResolvedMaterial> resolved, OreGeneration generation) {
        Map<ResourceLocation, Swap> out = new HashMap<>();
        resolved.forEach((material, rm) -> rm.forms().forEach((form, f) -> {
            OreGeneration.Mode mode = generation.mode(material);
            if (mode == OreGeneration.Mode.KEEP || !isOre(form.name()) || !PackContent.isUnified(f)) return;
            var kept = block(f.canonical().orElseThrow());
            if (kept == null) return;
            ResourceLocation keptId = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(kept);
            Set<String> properties = new HashSet<>();
            kept.getStateDefinition().getProperties().forEach(p -> properties.add(p.getName()));
            for (ResourceLocation alt : f.alternatives()) {
                var block = block(alt);
                if (block == null) continue;
                ResourceLocation blockId = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block);
                out.put(blockId, new Swap(alt, blockId, keptId, Set.copyOf(properties), mode));
            }
        }));
        return out;
    }

    private static net.minecraft.world.level.block.Block block(ResourceLocation item) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(item) instanceof net.minecraft.world.item.BlockItem b ? b.getBlock() : null;
    }

    /** The ore content for the pack, on top of {@code base}; nothing is read when no material changes its generation. */
    public static PackContent.Content with(PackContent.Content base, MinecraftServer server, SortedMap<MaterialId, ResolvedMaterial> resolved,
                                           OreGeneration generation) {
        Map<ResourceLocation, Swap> swaps = swaps(resolved, generation);
        if (swaps.isEmpty()) return base;
        PackContent.Content ores = plan(server, swaps);
        Map<String, JsonElement> files = new TreeMap<>(base.files());
        files.putAll(ores.files());
        List<PackContent.Effect> effects = new ArrayList<>(base.effects());
        effects.addAll(ores.effects());
        effects.sort(java.util.Comparator.comparing(PackContent.Effect::kind).thenComparing(PackContent.Effect::target).thenComparing(PackContent.Effect::item));
        return new PackContent.Content(files, List.copyOf(effects));
    }

    /** {@link #plan(List, Map, Predicate)} on the pack's own feature files, each rewrite decoded by the game. */
    public static PackContent.Content plan(MinecraftServer server, Map<ResourceLocation, Swap> swaps) {
        return plan(features(server, swaps.keySet()), swaps, f -> decodes(server, f));
    }

    /**
     * The feature files that name one of these blocks, as the pack has them without Material Nexus, plus every placed
     * feature that points to a configured one by id (the configured file tells what it generates). Text is checked before parsing.
     */
    private static List<Feature> features(MinecraftServer server, Set<ResourceLocation> blocks) {
        List<String> quoted = blocks.stream().map(b -> "\"" + b + "\"").toList();
        List<Feature> out = new ArrayList<>();
        for (String folder : List.of(CONFIGURED, PLACED)) {
            String prefix = "worldgen/" + folder + "/";
            server.getResourceManager().listResourceStacks("worldgen/" + folder, p -> p.getPath().endsWith(".json")).forEach((file, stack) -> {
                var text = RecipeSources.originalText(stack);
                if (text.isEmpty()) return;
                boolean named = quoted.stream().anyMatch(text.get()::contains);
                if (!named && folder.equals(CONFIGURED)) return;
                try {
                    if (!(JsonParser.parseString(text.get()) instanceof JsonObject json)) return;
                    if (!named && !(json.get("feature") instanceof com.google.gson.JsonPrimitive)) return;
                    String path = file.getPath().substring(prefix.length(), file.getPath().length() - ".json".length());
                    out.add(new Feature(folder, ResourceLocation.fromNamespaceAndPath(file.getNamespace(), path), json));
                } catch (RuntimeException e) {
                    // An unreadable file is the game's to report, not ours.
                }
            });
        }
        return out;
    }

    private static boolean decodes(MinecraftServer server, Feature f) {
        var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, server.registryAccess());
        return (f.folder().equals(CONFIGURED)
                ? net.minecraft.world.level.levelgen.feature.ConfiguredFeature.DIRECT_CODEC.parse(ops, f.json()).result()
                : net.minecraft.world.level.levelgen.placement.PlacedFeature.DIRECT_CODEC.parse(ops, f.json()).result()).isPresent();
    }
}
