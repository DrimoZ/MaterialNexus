package dev.drimoz.materialnexus;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.drimoz.materialnexus.core.policy.OreGeneration;
import dev.drimoz.materialnexus.datapack.OreFeatures;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ADR-026: ore features follow the applied ore. */
class OreFeaturesTest {
    private static final ResourceLocation ALT = ResourceLocation.parse("modx:zinc_ore");
    private static final ResourceLocation KEPT = ResourceLocation.parse("create:zinc_ore");

    private static OreFeatures.Feature configured(String id, String... blocks) {
        StringBuilder targets = new StringBuilder();
        for (String b : blocks) {
            if (targets.length() > 0) targets.append(',');
            targets.append("{\"target\":{\"predicate_type\":\"minecraft:tag_match\",\"tag\":\"minecraft:stone_ore_replaceables\"},"
                    + "\"state\":{\"Name\":\"").append(b).append("\",\"Properties\":{\"lit\":\"false\"}}}");
        }
        JsonObject json = JsonParser.parseString("{\"type\":\"minecraft:ore\",\"config\":{\"size\":9,\"discard_chance_on_air_exposure\":0,\"targets\":["
                + targets + "]}}").getAsJsonObject();
        return new OreFeatures.Feature("configured_feature", ResourceLocation.parse(id), json);
    }

    private static OreFeatures.Feature placed(String id, String configured) {
        return new OreFeatures.Feature("placed_feature", ResourceLocation.parse(id),
                JsonParser.parseString("{\"feature\":\"" + configured + "\",\"placement\":[]}").getAsJsonObject());
    }

    private static Map<ResourceLocation, OreFeatures.Swap> swaps(OreGeneration.Mode mode) {
        return Map.of(ALT, new OreFeatures.Swap(ResourceLocation.parse("modx:zinc_ore_item"), ALT, KEPT, Set.of(), mode));
    }

    @Test
    void replaceRewritesTheStateAndASecondPassChangesNothing() {
        var feature = configured("modx:ore_zinc", ALT.toString());
        var content = OreFeatures.plan(List.of(feature, placed("modx:ore_zinc", "modx:ore_zinc")), swaps(OreGeneration.Mode.REPLACE), f -> true);

        JsonObject written = content.files().get("data/modx/worldgen/configured_feature/ore_zinc.json").getAsJsonObject();
        JsonObject state = written.getAsJsonObject("config").getAsJsonArray("targets").get(0).getAsJsonObject().getAsJsonObject("state");
        assertEquals(KEPT.toString(), state.get("Name").getAsString());
        assertFalse(state.has("Properties"), "properties the kept block lacks are dropped");
        assertEquals(1, content.files().size(), "the placed feature points to the configured one and is not rewritten");
        assertTrue(content.effects().stream().anyMatch(e -> e.kind().equals(OreFeatures.REPLACE) && e.target().equals(feature.id())));

        var again = OreFeatures.plan(List.of(new OreFeatures.Feature(feature.folder(), feature.id(), written)), swaps(OreGeneration.Mode.REPLACE), f -> true);
        assertTrue(again.files().isEmpty(), "nothing left to rewrite");
    }

    @Test
    void anUnreadableRewriteIsNotWritten() {
        var content = OreFeatures.plan(List.of(configured("modx:ore_zinc", ALT.toString())), swaps(OreGeneration.Mode.REPLACE), f -> false);
        assertTrue(content.files().isEmpty());
        assertEquals(OreFeatures.INVALID, content.effects().get(0).kind());
    }

    @Test
    void removeTakesOutOnlyFeaturesThatPlaceNothingElse() {
        var features = List.of(configured("modx:ore_zinc", ALT.toString()), placed("modx:ore_zinc", "modx:ore_zinc"),
                configured("modx:ore_mixed", ALT.toString(), "minecraft:iron_ore"), placed("modx:ore_mixed", "modx:ore_mixed"));
        var content = OreFeatures.plan(features, swaps(OreGeneration.Mode.REMOVE), f -> true);

        JsonObject modifier = content.files().get("data/materialnexus/neoforge/biome_modifier/ore_generation.json").getAsJsonObject();
        assertEquals("neoforge:remove_features", modifier.get("type").getAsString());
        assertEquals(1, modifier.getAsJsonArray("features").size());
        assertEquals("modx:ore_zinc", modifier.getAsJsonArray("features").get(0).getAsString());
        assertTrue(content.effects().stream().anyMatch(e -> e.kind().equals(OreFeatures.LEFT) && e.target().getPath().equals("ore_mixed")));
    }

    @Test
    void featuresNamingWhatTheGameLacksAreDroppedBeforeLoading(@org.junit.jupiter.api.io.TempDir java.nio.file.Path pack) throws Exception {
        var replaced = OreFeatures.plan(List.of(configured("modx:ore_zinc", ALT.toString())), swaps(OreGeneration.Mode.REPLACE), f -> true);
        var removed = OreFeatures.plan(List.of(configured("modx:ore_zinc", ALT.toString()), placed("modx:ore_zinc", "modx:ore_zinc"),
                configured("mody:ore_zinc", ALT.toString()), placed("mody:ore_zinc", "mody:ore_zinc")), swaps(OreGeneration.Mode.REMOVE), f -> true);
        for (var files : List.of(replaced.files(), removed.files())) {
            for (var e : files.entrySet()) {
                var file = pack.resolve(e.getKey());
                java.nio.file.Files.createDirectories(file.getParent());
                java.nio.file.Files.writeString(file, e.getValue().toString());
            }
        }
        // The kept ore's mod (create) and mody are gone.
        var changed = OreFeatures.pruneStale(pack, id -> !id.getNamespace().equals("create"), ns -> !ns.equals("mody"));

        assertEquals(2, changed.size(), changed.toString());
        assertFalse(java.nio.file.Files.exists(pack.resolve("data/modx/worldgen/configured_feature/ore_zinc.json")), "the pack's own feature applies again");
        var modifier = JsonParser.parseString(java.nio.file.Files.readString(pack.resolve("data/materialnexus/neoforge/biome_modifier/ore_generation.json")));
        assertEquals("[\"modx:ore_zinc\"]", modifier.getAsJsonObject().getAsJsonArray("features").toString());
        assertTrue(OreFeatures.pruneStale(pack, id -> !id.getNamespace().equals("create"), ns -> !ns.equals("mody")).isEmpty(), "a second pass changes nothing");
    }

    @Test
    void anOreNoFileNamesIsListedAndBadModesFail() {
        var content = OreFeatures.plan(List.of(configured("minecraft:ore_iron", "minecraft:iron_ore")), swaps(OreGeneration.Mode.REPLACE), f -> true);
        assertEquals(List.of(OreFeatures.NOT_FOUND), content.effects().stream().map(e -> e.kind()).toList());

        assertEquals(OreGeneration.Mode.REMOVE, OreGeneration.parse(Map.of("*", "replace", "zinc", "remove"), "global.json")
                .mode(new dev.drimoz.materialnexus.core.domain.MaterialId("zinc")));
        assertThrows(IllegalArgumentException.class, () -> OreGeneration.parse(Map.of("zinc", "delete"), "global.json"));
    }
}
