package dev.drimoz.materialnexus.gametest;

import dev.drimoz.materialnexus.MaterialNexus;
import dev.drimoz.materialnexus.command.MaterialsCommand;
import dev.drimoz.materialnexus.conversion.ItemConversions;
import dev.drimoz.materialnexus.core.discovery.DiscoveredMaterials;
import dev.drimoz.materialnexus.core.domain.FormId;
import dev.drimoz.materialnexus.core.domain.MaterialId;
import dev.drimoz.materialnexus.core.resolution.SnapshotManager;
import dev.drimoz.materialnexus.datapack.GeneratedPack;
import dev.drimoz.materialnexus.datapack.MnxPaths;
import dev.drimoz.materialnexus.datapack.PackContent;
import dev.drimoz.materialnexus.datapack.RecipeRewrites;
import dev.drimoz.materialnexus.datapack.RecipeSources;
import dev.drimoz.materialnexus.integration.RecipeFormats;
import dev.drimoz.materialnexus.registry.MnxItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Runtime acceptance tests; one per critical behavior. */
@GameTestHolder(MaterialNexus.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MaterialNexusGameTests {
    private MaterialNexusGameTests() { }

    /**
     * MNX-015..018: real Create, Mekanism, IE and MI recipes are recognized and rewritten (skipped when the mods are
     * absent, and with Almost Unified, which has already unified those outputs at load).
     */
    @GameTest(template = "empty")
    public static void createAndMekanismRecipesAreRewritten(GameTestHelper helper) {
        if (ModList.get().isLoaded(dev.drimoz.materialnexus.core.policy.AlmostUnified.MOD_ID)
                || !ModList.get().isLoaded("create") || !ModList.get().isLoaded("mekanism")
                || !ModList.get().isLoaded("immersiveengineering") || !ModList.get().isLoaded("modern_industrialization")) {
            helper.succeed();
            return;
        }
        var conversions = java.util.Map.of(
                ResourceLocation.fromNamespaceAndPath("create", "copper_sheet"), ResourceLocation.fromNamespaceAndPath("immersiveengineering", "plate_copper"),
                ResourceLocation.fromNamespaceAndPath("mekanism", "dust_copper"), ResourceLocation.fromNamespaceAndPath("modern_industrialization", "copper_dust"),
                ResourceLocation.fromNamespaceAndPath("immersiveengineering", "dust_copper"), ResourceLocation.fromNamespaceAndPath("modern_industrialization", "copper_dust"),
                ResourceLocation.fromNamespaceAndPath("modern_industrialization", "copper_plate"), ResourceLocation.fromNamespaceAndPath("immersiveengineering", "plate_copper"));
        var formats = RecipeFormats.load(helper.getLevel().getServer().getResourceManager());
        var plan = RecipeRewrites.plan(RecipeSources.collect(helper.getLevel().getServer(), conversions, formats, java.util.List.of()), conversions, formats);
        var rewritten = plan.effects().stream().filter(e -> e.kind().equals(RecipeRewrites.REWRITE)).map(e -> e.target().getNamespace()).toList();
        helper.assertTrue(rewritten.contains("create"), "a Create recipe producing the copper sheet should be rewritten, got " + plan.effects());
        helper.assertTrue(rewritten.contains("mekanism"), "a Mekanism recipe producing or consuming copper dust should be rewritten, got " + plan.effects());
        helper.assertTrue(rewritten.contains("immersiveengineering"), "an IE recipe producing copper dust should be rewritten, got " + plan.effects());
        helper.assertTrue(rewritten.contains("modern_industrialization"), "an MI recipe producing the copper plate should be rewritten, got " + plan.effects());
        helper.succeed();
    }

    /**
     * MNX-118: the fixture datapack mnx_fixture (src/gametest-fixtures) switches minecraft:lapis_lazuli off, replaces
     * minecraft:lapis_block and edits forge:gems/lapis; each is attributed to it, and the switched-off recipe is still listed.
     */
    @GameTest(template = "empty")
    public static void datapackEditsAreAttributed(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        String pack = "file/mnx_fixture";
        var lapis = SnapshotManager.current().materials().get(new MaterialId("lapis"));
        helper.assertTrue(lapis != null, "lapis should be discovered");
        var gems = dev.drimoz.materialnexus.datapack.RecipeFamilies.family(server, lapis.forms().get(new FormId("gem")));
        var off = gems.stream().filter(r -> r.recipe().equals(ResourceLocation.parse("minecraft:lapis_lazuli"))).findFirst();
        helper.assertTrue(off.isPresent() && off.get().status() == dev.drimoz.materialnexus.datapack.RecipeFamilies.Status.PACK_DISABLED
                && off.get().editedBy().equals(java.util.Optional.of(pack)), "lapis_lazuli should be listed as switched off by the datapack, got " + off);
        var blocks = dev.drimoz.materialnexus.datapack.RecipeFamilies.family(server, lapis.forms().get(new FormId("block")));
        var replaced = blocks.stream().filter(r -> r.recipe().equals(ResourceLocation.parse("minecraft:lapis_block"))).findFirst();
        helper.assertTrue(replaced.isPresent() && replaced.get().editedBy().equals(java.util.Optional.of(pack)),
                "lapis_block should be listed as replaced by the datapack, got " + replaced);
        // MNX-120: only the fixture is a datapack of the pack: no mod jar or built-in pack is taken for one.
        var attributed = new java.util.TreeSet<>(dev.drimoz.materialnexus.datapack.PackEdits.of(server).recipes().values());
        helper.assertTrue(attributed.equals(java.util.Set.of(pack)), "only the fixture should be attributed recipes, got " + attributed);
        var tag = dev.drimoz.materialnexus.datapack.PackEdits.of(server).tags().get(ResourceLocation.parse("forge:gems/lapis"));
        helper.assertTrue(tag != null && tag.equals(java.util.List.of(new dev.drimoz.materialnexus.datapack.PackEdits.TagEdit(pack, false,
                java.util.List.of(ResourceLocation.parse("minecraft:lapis_lazuli")), java.util.List.of(ResourceLocation.parse("minecraft:lapis_block"))))),
                "the datapack's edit of forge:gems/lapis should be read, got " + tag);
        helper.succeed();
    }

    /** MNX-009: the recipe family of copper ingots lists real recipes producing the canonical item. */
    @GameTest(template = "empty")
    public static void copperIngotRecipeFamilyIsListed(GameTestHelper helper) {
        var form = SnapshotManager.current().materials().get(new MaterialId("copper")).forms().get(new FormId("ingot"));
        var rows = dev.drimoz.materialnexus.datapack.RecipeFamilies.family(helper.getLevel().getServer(), form);
        helper.assertTrue(rows.stream().anyMatch(r -> r.status() == dev.drimoz.materialnexus.datapack.RecipeFamilies.Status.CANONICAL),
                "copper ingot family should contain recipes making the canonical item, got " + rows.size() + " rows");
        // MNX-117: a vanilla recipe has a file the generated pack can switch off, and what it makes is read from it.
        var vanilla = rows.stream().filter(r -> r.recipe().getNamespace().equals("minecraft")).findFirst();
        helper.assertTrue(vanilla.isPresent() && vanilla.get().removal() == dev.drimoz.materialnexus.datapack.RecipeFamilies.Removal.ALLOWED,
                "a vanilla copper ingot recipe should be removable, got " + vanilla);
        var removable = RecipeSources.removable(helper.getLevel().getServer(), java.util.List.of(vanilla.get().recipe(),
                ResourceLocation.fromNamespaceAndPath("materialnexus", "nothing_here")), RecipeFormats.load(helper.getLevel().getServer().getResourceManager()));
        helper.assertTrue(removable.equals(java.util.Map.of(vanilla.get().recipe(), vanilla.get().output())),
                "only the vanilla recipe should be removable, making its output, got " + removable);
        helper.succeed();
    }

    /**
     * MNX-076: the fixture script materialnexus_unify.js replaces Mekanism's tin ingot by Thermal's in recipes and removes
     * GregTech's and IE's nickel dusts from their tag; both decisions are read back (run with -Pkubejs, skipped otherwise).
     */
    @GameTest(template = "empty")
    public static void scriptDecisionsAreRead(GameTestHelper helper) {
        if (!ModList.get().isLoaded("kubejs") || !ModList.get().isLoaded("mekanism") || !ModList.get().isLoaded("thermal") || !ModList.get().isLoaded("gtceu")) {
            helper.succeed();
            return;
        }
        var kept = new java.util.HashMap<String, java.util.Optional<ResourceLocation>>();
        SnapshotManager.current().scriptDecisions().forEach(d -> kept.put(d.key().toString(), d.kept()));
        helper.assertTrue(kept.getOrDefault("tin/ingot", java.util.Optional.empty())
                        .equals(java.util.Optional.of(ResourceLocation.fromNamespaceAndPath("thermal", "tin_ingot"))),
                "the script's replaceOutput should decide tin/ingot for Thermal, got " + kept);
        helper.assertTrue(kept.getOrDefault("nickel/dust", java.util.Optional.empty())
                        .equals(java.util.Optional.of(ResourceLocation.fromNamespaceAndPath("thermal", "nickel_dust"))),
                "the script's tag removal should decide nickel/dust for Thermal, got " + kept);
        // MNX-077: and both are placed on the fixture's lines.
        var seen = new java.util.HashMap<String, java.util.List<String>>();
        SnapshotManager.current().scriptDecisions().forEach(d -> seen.put(d.key().toString(), d.seenIn()));
        helper.assertTrue(seen.get("tin/ingot").contains("materialnexus_unify.js:4") && seen.get("nickel/dust").contains("materialnexus_unify.js:8"),
                "decisions should be placed on the fixture's lines, got " + seen);
        helper.succeed();
    }

    /** MNX-019: the five shipped presets are loaded with the data. */
    @GameTest(template = "empty")
    public static void shippedPresetsAreLoaded(GameTestHelper helper) {
        var presets = dev.drimoz.materialnexus.datapack.Presets.all().keySet();
        helper.assertTrue(presets.size() >= 5 && presets.contains(ResourceLocation.fromNamespaceAndPath("materialnexus", "tech_pack")),
                "shipped presets should be loaded, got " + presets);
        helper.succeed();
    }

    /** MNX-033: shipped material definitions are loaded by the data reload, before discovery uses them. */
    @GameTest(template = "empty")
    public static void shippedMaterialDefinitionsAreLoaded(GameTestHelper helper) {
        helper.assertTrue(new MaterialId("aluminum").equals(dev.drimoz.materialnexus.datapack.MaterialDefinitions.aliases().get("aluminium")),
                "the shipped aluminium alias should be loaded, got " + dev.drimoz.materialnexus.datapack.MaterialDefinitions.aliases());
        helper.succeed();
    }

    /** MNX-032: /materials report runs from the server console and writes the analysis. */
    @GameTest(template = "empty")
    public static void reportCommandWritesTheAnalysis(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "materials report");
        var file = MnxPaths.root().resolve("report.md");
        try {
            String report = java.nio.file.Files.readString(file);
            helper.assertTrue(report.contains("## copper") && report.contains("| ingot |"), "report should describe copper ingots");
        } catch (java.io.IOException e) {
            helper.fail("report not written: " + e.getMessage());
        }
        helper.succeed();
    }

    /** MNX-010: iron has every standard conversion in a real pack, so no proposal may appear (no false positives). */
    @GameTest(template = "empty")
    public static void ironHasNoMissingRecipeProposals(GameTestHelper helper) {
        var missing = dev.drimoz.materialnexus.datapack.RecipeEdges.missing(helper.getLevel().getServer(),
                SnapshotManager.current().discovered(), new MaterialId("iron"));
        helper.assertTrue(missing.isEmpty(), "iron should have no missing conversion, got " + missing);
        // MNX-052: the per-item counts shown when choosing come from the same recipe pass.
        var ingot = ResourceLocation.withDefaultNamespace("iron_ingot");
        var usage = dev.drimoz.materialnexus.datapack.RecipeEdges.usage(dev.drimoz.materialnexus.datapack.RecipeEdges.edges(helper.getLevel().getServer()), java.util.Set.of(ingot)).get(ingot);
        helper.assertTrue(usage.produced() > 0 && usage.used() > 0, "iron ingot should be made and used by recipes, got " + usage);
        helper.succeed();
    }

    /** MNX-025: real recipes are read with their JSON from the resource stack and vanilla outputs are rewritten. */
    @GameTest(template = "empty")
    public static void vanillaRecipesProducingAnAlternativeAreRewritten(GameTestHelper helper) {
        ResourceLocation copper = ResourceLocation.withDefaultNamespace("copper_ingot");
        ResourceLocation iron = ResourceLocation.withDefaultNamespace("iron_ingot");
        var formats = RecipeFormats.load(helper.getLevel().getServer().getResourceManager());
        var sources = RecipeSources.collect(helper.getLevel().getServer(), java.util.Map.of(copper, iron), formats, java.util.List.of());
        var plan = RecipeRewrites.plan(sources, java.util.Map.of(copper, iron), formats);
        var fromBlock = new PackContent.Effect(RecipeRewrites.REWRITE, ResourceLocation.withDefaultNamespace("copper_ingot"), iron);
        helper.assertTrue(plan.effects().contains(fromBlock), "minecraft:copper_ingot should be rewritten, got " + plan.effects());
        helper.assertTrue(plan.files().get("data/minecraft/recipes/copper_ingot.json").toString().contains("\"item\":\"minecraft:iron_ingot\""),
                "rewritten JSON must produce the canonical item");
        helper.succeed();
    }

    /**
     * MNX-036: process rules on the real loaded recipes generate recipes the game itself can decode, with the
     * requested ratio. Nuggets everywhere; with Immersive Engineering, rods in its metal press too.
     */
    @GameTest(template = "empty")
    public static void processRulesGenerateLoadableRecipes(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var nugget = new dev.drimoz.materialnexus.core.policy.ProcessRules.Route(
                ResourceLocation.withDefaultNamespace("crafting_shapeless"), new FormId("ingot"), 1, 8);
        var rules = new java.util.HashMap<FormId, dev.drimoz.materialnexus.core.policy.ProcessRules.Rule>();
        rules.put(new FormId("nugget"), new dev.drimoz.materialnexus.core.policy.ProcessRules.Rule(java.util.List.of(nugget), false, true));
        if (ModList.get().isLoaded("immersiveengineering")) {
            rules.put(new FormId("rod"), new dev.drimoz.materialnexus.core.policy.ProcessRules.Rule(java.util.List.of(
                    new dev.drimoz.materialnexus.core.policy.ProcessRules.Route(ResourceLocation.fromNamespaceAndPath("immersiveengineering", "metal_press"),
                            new FormId("ingot"), 1, 3)), false, true));
        }
        var policy = dev.drimoz.materialnexus.core.policy.ResolutionPolicy.NONE.withProcesses(rules);
        var formats = RecipeFormats.load(server.getResourceManager());
        var plan = dev.drimoz.materialnexus.datapack.ProcessPlanner.plan(RecipeSources.known(server, formats, java.util.List.of()), formats,
                dev.drimoz.materialnexus.core.resolution.CanonicalResolver.resolve(SnapshotManager.current().discovered(), policy), policy);

        var generated = plan.effects().stream().filter(e -> e.kind().equals(dev.drimoz.materialnexus.datapack.ProcessPlanner.PROCESS)).toList();
        helper.assertTrue(generated.stream().anyMatch(e -> e.item().equals(ResourceLocation.withDefaultNamespace("iron_nugget"))),
                "iron nuggets 1 → 8 should be generated, got " + plan.effects());
        for (var e : generated) {
            var json = plan.files().get("data/materialnexus/recipes/" + e.target().getPath() + ".json").getAsJsonObject().deepCopy();
            json.remove("conditions");
            var recipe = RecipeSources.decodeError(json);
            helper.assertTrue(recipe.isEmpty(), e.target() + " does not decode: " + recipe.orElse("") + " " + json);
        }
        var iron = plan.files().get("data/materialnexus/recipes/" + dev.drimoz.materialnexus.datapack.ProcessPlanner.recipeId(
                new dev.drimoz.materialnexus.core.domain.MaterialForm(new MaterialId("iron"), new FormId("nugget")), nugget).getPath() + ".json");
        helper.assertTrue(iron != null && iron.toString().contains("\"count\":8"), "iron nugget recipe must give 8, got " + iron);
        helper.succeed();
    }

    /**
     * MNX-039: an item listed in items.json (fixture: netherite rod) is registered at startup, joins its convention tag
     * through the created-items pack, and discovery sees it as netherite's rod.
     */
    @GameTest(template = "empty")
    public static void createdItemIsRegisteredTaggedAndDiscovered(GameTestHelper helper) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MaterialNexus.MOD_ID, "netherite_rod");
        helper.assertTrue(net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id), "netherite_rod should be registered");
        var tag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, ResourceLocation.parse("forge:rods/netherite"));
        helper.assertTrue(new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id)).is(tag), "netherite_rod should be in #c:rods/netherite");
        var providers = SnapshotManager.current().discovered().providers(new MaterialId("netherite"), new FormId("rod"));
        helper.assertTrue(providers.stream().anyMatch(p -> p.resource().equals(id)), "discovery should see the netherite rod, got " + providers);
        helper.succeed();
    }

    /**
     * MNX-043: with the addon formats, unifying electrum wire on IE's rewrites Create Crafts &amp; Additions' rolling
     * recipe instead of listing it as unsupported.
     */
    @GameTest(template = "empty")
    public static void addonRecipesAreRewritten(GameTestHelper helper) {
        if (!ModList.get().isLoaded("createaddition")) { helper.succeed(); return; }
        var server = helper.getLevel().getServer();
        var conversions = java.util.Map.of(ResourceLocation.parse("createaddition:electrum_wire"), ResourceLocation.parse("immersiveengineering:wire_electrum"));
        var formats = RecipeFormats.load(server.getResourceManager());
        var plan = RecipeRewrites.plan(RecipeSources.collect(server, conversions, formats, java.util.List.of()), conversions, formats);
        helper.assertTrue(plan.effects().stream().noneMatch(e -> e.kind().equals(RecipeRewrites.UNSUPPORTED) && e.target().getNamespace().equals("createaddition")),
                "createaddition recipes should all be handled, got " + plan.effects());
        helper.assertTrue(plan.effects().stream().anyMatch(e -> e.kind().equals(RecipeRewrites.REWRITE) && e.target().getNamespace().equals("createaddition")),
                "the createaddition rolling recipe should be rewritten, got " + plan.effects());
        helper.succeed();
    }

    /**
     * MNX-124 (ADR-025, field report), with {@code -Pcases}: every Immersive Geology and Voltex item of a shared form unified
     * away. Their machines have no recipe format: the foundry still gets the kept items out, plate tags in, and every recipe
     * written is one the game reads.
     */
    @GameTest(template = "empty")
    public static void recipesWithoutAFormatAreRewritten(GameTestHelper helper) {
        if (!ModList.get().isLoaded("immersivegeology") || !ModList.get().isLoaded("industrial_core")) { helper.succeed(); return; }
        var server = helper.getLevel().getServer();
        var snapshot = SnapshotManager.current();
        java.util.function.Predicate<ResourceLocation> reported = i -> i.getNamespace().equals("immersivegeology") || i.getNamespace().equals("industrial_core");
        java.util.Map<ResourceLocation, ResourceLocation> conversions = new java.util.TreeMap<>();
        java.util.List<RecipeRewrites.UnifiedForm> forms = new java.util.ArrayList<>();
        snapshot.discovered().materials().forEach((material, byForm) -> {
            java.util.Set<ResourceLocation> materialItems = new java.util.HashSet<>();
            byForm.values().forEach(ps -> ps.forEach(p -> materialItems.add(p.resource())));
            byForm.forEach((form, ps) -> {
                var items = ps.stream().map(p -> p.resource()).sorted().toList();
                var kept = items.stream().filter(reported.negate()).findFirst();
                var alts = items.stream().filter(reported).toList();
                if (kept.isEmpty() || alts.isEmpty()) return;
                alts.forEach(a -> conversions.put(a, kept.get()));
                dev.drimoz.materialnexus.core.discovery.TagDiscovery.conventionTag(material, form)
                        .ifPresent(tag -> forms.add(new RecipeRewrites.UnifiedForm(tag, kept.get(), alts, materialItems)));
            });
        });
        var formats = RecipeFormats.load(server.getResourceManager());
        var decoder = RecipeSources.decoder(server);
        var plan = RecipeRewrites.plan(RecipeSources.collect(server, conversions, formats, java.util.List.of()), conversions, formats,
                dev.drimoz.materialnexus.core.policy.AlmostUnified.Ownership.ALL, RecipeRewrites.inputTags(forms, snapshot.conventionTags()), decoder);
        var byKeys = plan.effects().stream().filter(e -> e.kind().equals(RecipeRewrites.BY_KEYS)).toList();
        var types = byKeys.stream().map(e -> e.item()).collect(java.util.stream.Collectors.toCollection(java.util.TreeSet::new));
        long tagInputs = plan.files().values().stream().filter(json -> json.toString().contains("\"tag\":\"forge:plates/")).count();
        var unread = plan.files().entrySet().stream().filter(e -> e.getValue().isJsonObject() && e.getValue().getAsJsonObject().has("type")
                && decoder.decode(e.getValue().getAsJsonObject()).isEmpty()).map(java.util.Map.Entry::getKey).toList();
        org.slf4j.LoggerFactory.getLogger("MNX-124").info("{} alternatives, {} recipes rewritten, {} without a format ({}), {} with a plate tag, {} left listed",
                conversions.size(), plan.effects().stream().filter(e -> e.kind().equals(RecipeRewrites.REWRITE)).count(), byKeys.size(), types,
                tagInputs, plan.effects().stream().filter(e -> e.kind().equals(RecipeRewrites.UNSUPPORTED)).count());
        helper.assertTrue(types.contains(ResourceLocation.parse("immersivegeology:foundry")), "the foundry should be rewritten by its keys, got " + types);
        helper.assertTrue(plan.effects().stream().anyMatch(e -> e.kind().equals(RecipeRewrites.REWRITE) && e.target().getNamespace().equals("industrial_core")), "Voltex (industrial_core) recipes should be rewritten through its format");
        helper.assertTrue(plan.effects().stream().noneMatch(e -> e.kind().equals(RecipeRewrites.UNSUPPORTED) && (e.target().getNamespace().equals("industrial_core") || e.target().getNamespace().equals("immersivegeology") && !e.target().getPath().startsWith("thermoelectric/"))), "only the thermoelectric structure block of Immersive Geology may stay listed, got " + plan.effects().stream().filter(e -> e.kind().equals(RecipeRewrites.UNSUPPORTED)).toList());
        helper.assertTrue(tagInputs > 0, "some input should become a plate tag");
        helper.assertTrue(unread.isEmpty(), "every rewritten recipe should decode, not " + unread);
        helper.succeed();
    }

    /**
     * MNX-126, with {@code -Pbatch}: every form with two items or more is unified (the first by id kept), and the recipe plan is
     * read as a report: what is rewritten, what stays listed and under which key. A recipe the game read before the rewrite
     * must still be read after it.
     */
    @GameTest(template = "empty")
    public static void recipesAreRewrittenAcrossTheBatch(GameTestHelper helper) {
        if (!ModList.get().isLoaded("tconstruct") || !ModList.get().isLoaded("botania")) { helper.succeed(); return; }
        var server = helper.getLevel().getServer();
        var snapshot = SnapshotManager.current();
        java.util.Map<ResourceLocation, ResourceLocation> conversions = new java.util.TreeMap<>();
        java.util.List<RecipeRewrites.UnifiedForm> forms = new java.util.ArrayList<>();
        snapshot.discovered().materials().forEach((material, byForm) -> {
            java.util.Set<ResourceLocation> materialItems = new java.util.HashSet<>();
            byForm.values().forEach(ps -> ps.forEach(p -> materialItems.add(p.resource())));
            byForm.forEach((form, ps) -> {
                var items = ps.stream().map(p -> p.resource()).sorted().toList();
                if (items.size() < 2) return;
                var kept = items.get(0);
                var alts = items.subList(1, items.size());
                alts.forEach(a -> conversions.put(a, kept));
                dev.drimoz.materialnexus.core.discovery.TagDiscovery.conventionTag(material, form)
                        .ifPresent(tag -> forms.add(new RecipeRewrites.UnifiedForm(tag, kept, alts, materialItems)));
            });
        });
        var formats = RecipeFormats.load(server.getResourceManager());
        var decoder = RecipeSources.decoder(server);
        var plan = RecipeRewrites.plan(RecipeSources.collect(server, conversions, formats, java.util.List.of()), conversions, formats,
                dev.drimoz.materialnexus.core.policy.AlmostUnified.Ownership.ALL, RecipeRewrites.inputTags(forms, snapshot.conventionTags()), decoder);
        var log = org.slf4j.LoggerFactory.getLogger("MNX-126");
        log.info("{} alternatives, {} recipes rewritten ({} by keys), {} disabled as duplicates, {} left listed", conversions.size(),
                plan.effects().stream().filter(e -> e.kind().equals(RecipeRewrites.REWRITE)).count(),
                plan.effects().stream().filter(e -> e.kind().equals(RecipeRewrites.BY_KEYS)).count(),
                plan.effects().stream().filter(e -> e.kind().equals(RecipeRewrites.DISABLE)).count(),
                plan.effects().stream().filter(e -> e.kind().equals(RecipeRewrites.UNSUPPORTED)).count());
        // A recipe whose JSON names no alternative but one tag holding it makes it through that tag: the pack removes
        // alternatives from the convention tags, so such a recipe is already settled ("TAG"), not left behind.
        var tags = snapshot.conventionTags();
        java.util.Map<String, java.util.List<String>> left = new java.util.TreeMap<>();
        plan.effects().stream().filter(e -> e.kind().equals(RecipeRewrites.UNSUPPORTED)).forEach(e -> {
            String where = RecipeSources.originalJson(server, e.target()).map(json -> {
                StringBuilder keys = new StringBuilder(String.valueOf(json.get("type")).replace("\"", ""));
                json.entrySet().forEach(k -> { if (k.getValue().toString().contains("\"" + e.item() + "\"")) keys.append(" key=").append(k.getKey()); });
                if (keys.indexOf(" key=") < 0) {
                    boolean viaTag = tags.entrySet().stream().anyMatch(t -> t.getValue().contains(e.item()) && json.toString().contains("\"" + t.getKey() + "\""));
                    keys.append(viaTag ? " TAG" : " NOKEY");
                }
                return keys.toString();
            }).orElse("no file");
            left.computeIfAbsent(where, w -> new java.util.ArrayList<>()).add(e.target() + " (" + e.item() + ")");
        });
        left.forEach((where, ids) -> log.info("LEFT {} x{} e.g. {}", where, ids.size(), ids.subList(0, Math.min(2, ids.size()))));
        var broken = new java.util.ArrayList<String>();
        plan.files().forEach((path, json) -> {
            String[] parts = path.split("/", 4);
            if (parts.length < 4 || !json.isJsonObject() || !json.getAsJsonObject().has("type")) return;
            var id = ResourceLocation.fromNamespaceAndPath(parts[1], parts[3].substring(0, parts[3].length() - ".json".length()));
            boolean before = RecipeSources.originalJson(server, id).map(o -> decoder.decode(o).isPresent()).orElse(false);
            if (before && decoder.decode(json.getAsJsonObject()).isEmpty()) broken.add(id.toString());
        });
        helper.assertTrue(broken.isEmpty(), "rewriting must not make a readable recipe unreadable: " + broken);
        helper.succeed();
    }

    /** MNX-090: with the Thermal format, unifying tin dust on Mekanism's rewrites Thermal's pulverizer recipes. */
    @GameTest(template = "empty")
    public static void thermalRecipesAreRewritten(GameTestHelper helper) {
        if (!ModList.get().isLoaded("thermal") || !ModList.get().isLoaded("mekanism")) { helper.succeed(); return; }
        var server = helper.getLevel().getServer();
        var conversions = java.util.Map.of(ResourceLocation.parse("thermal:tin_dust"), ResourceLocation.parse("mekanism:dust_tin"));
        var formats = RecipeFormats.load(server.getResourceManager());
        var plan = RecipeRewrites.plan(RecipeSources.collect(server, conversions, formats, java.util.List.of()), conversions, formats);
        helper.assertTrue(plan.effects().stream().noneMatch(e -> e.kind().equals(RecipeRewrites.UNSUPPORTED) && e.target().getNamespace().equals("thermal")),
                "thermal recipes should all be handled, got " + plan.effects());
        helper.assertTrue(plan.effects().stream().anyMatch(e -> e.kind().equals(RecipeRewrites.REWRITE) && e.target().getPath().contains("pulverizer")),
                "a Thermal pulverizer recipe should be rewritten, got " + plan.effects());
        helper.succeed();
    }

    /**
     * MNX-044: a worst-case Preview on the dev pack (every suggestion accepted, rules on three forms) stays interactive.
     * Logs each step; fails above 5 s, which is when a recipe index becomes worth its complexity.
     */
    @GameTest(template = "empty", timeoutTicks = 2000)
    public static void fullPreviewOnTheDevPackIsFast(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var snapshot = SnapshotManager.current();
        long t0 = System.nanoTime();
        var explicit = new java.util.HashMap<dev.drimoz.materialnexus.core.domain.MaterialForm, ResourceLocation>();
        dev.drimoz.materialnexus.network.SuggestionsPayload.of(snapshot).changes().forEach(c -> explicit.put(
                new dev.drimoz.materialnexus.core.domain.MaterialForm(new MaterialId(c.material()), new FormId(c.form())), c.provider()));
        var ingot = new FormId("ingot");
        var rules = new java.util.HashMap<FormId, dev.drimoz.materialnexus.core.policy.ProcessRules.Rule>();
        for (String form : java.util.List.of("rod", "plate", "wire")) {
            rules.put(new FormId(form), new dev.drimoz.materialnexus.core.policy.ProcessRules.Rule(java.util.List.of(
                    new dev.drimoz.materialnexus.core.policy.ProcessRules.Route(ResourceLocation.withDefaultNamespace("crafting_shapeless"), ingot, 1, 2)), true, true));
        }
        var policy = dev.drimoz.materialnexus.core.policy.ResolutionPolicy.NONE.withExplicit(explicit).withProcesses(rules);
        var resolved = dev.drimoz.materialnexus.core.resolution.CanonicalResolver.resolve(snapshot.discovered(), policy);
        long t1 = System.nanoTime();
        var formats = RecipeFormats.load(server.getResourceManager());
        var known = RecipeSources.known(server, formats, java.util.List.of());
        long t2 = System.nanoTime();
        var content = PackContent.full(resolved, policy, false, (conversions, ownership) -> RecipeRewrites.plan(
                RecipeSources.collect(server, conversions, formats, java.util.List.of(), known), conversions, formats, ownership));
        long t3 = System.nanoTime();
        var processes = dev.drimoz.materialnexus.datapack.ProcessPlanner.plan(known, formats, resolved, policy);
        long t4 = System.nanoTime();
        // As PolicyHandler.packContent ends: every written recipe decoded, then guarded by item_exists conditions.
        var checked = PackContent.withItemConditions(PackContent.withValidRecipes(PackContent.withProcesses(content, processes),
                json -> RecipeSources.decodeError(json).isEmpty()), formats);
        long t5 = System.nanoTime();
        org.slf4j.LoggerFactory.getLogger("MaterialNexusPerf").info(
                "Preview: {} choices, resolve {} ms, read {} recipes {} ms, unification+rewrites {} ms ({} effects), processes {} ms ({} effects), "
                        + "validation+conditions {} ms ({} files), total {} ms",
                explicit.size(), (t1 - t0) / 1_000_000, known.size(), (t2 - t1) / 1_000_000, (t3 - t2) / 1_000_000, content.effects().size(),
                (t4 - t3) / 1_000_000, processes.effects().size(), (t5 - t4) / 1_000_000, checked.files().size(), (t5 - t0) / 1_000_000);
        helper.assertTrue((t5 - t0) / 1_000_000 < 5000, "full preview took " + (t5 - t0) / 1_000_000 + " ms");
        helper.succeed();
    }

    /**
     * MNX-066 (ADR-012): with the real Almost Unified loaded (`-Pau`) and no domain given to Material Nexus, a full
     * preview of every suggestion generates no tag edit, rewrite or disable, and notes each domain left to AU.
     * Without AU it has nothing to check.
     */
    @GameTest(template = "empty")
    public static void almostUnifiedKeepsTheDomainsItWasNotGiven(GameTestHelper helper) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded(dev.drimoz.materialnexus.core.policy.AlmostUnified.MOD_ID)) {
            helper.succeed();
            return;
        }
        var server = helper.getLevel().getServer();
        var snapshot = SnapshotManager.current();
        var explicit = new java.util.HashMap<dev.drimoz.materialnexus.core.domain.MaterialForm, ResourceLocation>();
        dev.drimoz.materialnexus.network.SuggestionsPayload.of(snapshot).changes().forEach(c -> explicit.put(
                new dev.drimoz.materialnexus.core.domain.MaterialForm(new MaterialId(c.material()), new FormId(c.form())), c.provider()));
        var policy = dev.drimoz.materialnexus.core.policy.ResolutionPolicy.NONE.withExplicit(explicit);
        var resolved = dev.drimoz.materialnexus.core.resolution.CanonicalResolver.resolve(snapshot.discovered(), policy);
        var formats = RecipeFormats.load(server.getResourceManager());
        var content = PackContent.full(resolved, policy, true, (conversions, ownership) -> RecipeRewrites.plan(
                RecipeSources.collect(server, conversions, formats, java.util.List.of()), conversions, formats, ownership));
        var kinds = content.effects().stream().map(PackContent.Effect::kind).collect(java.util.stream.Collectors.groupingBy(k -> k, java.util.stream.Collectors.counting()));
        helper.assertTrue(!kinds.containsKey(PackContent.TAG_REMOVE) && !kinds.containsKey(RecipeRewrites.REWRITE) && !kinds.containsKey(RecipeRewrites.DISABLE),
                "Material Nexus acted in a domain left to Almost Unified: " + kinds);
        helper.assertTrue(kinds.getOrDefault(PackContent.ALMOST_UNIFIED, 0L) == dev.drimoz.materialnexus.core.policy.AlmostUnified.Domain.values().length,
                "every domain left to Almost Unified is noted: " + kinds);
        org.slf4j.LoggerFactory.getLogger("MaterialNexusAU").info("With Almost Unified: {} suggestions, effects {}", explicit.size(), kinds);
        helper.succeed();
    }

    /**
     * MNX-037: every shipped process template whose machine is loaded, filled for iron, is a recipe the game decodes.
     * A template with a broken shape would otherwise only show up as "recipe_invalid" in a player's Preview.
     */
    @GameTest(template = "empty")
    public static void shippedProcessTemplatesDecode(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var ingredient = new com.google.gson.JsonObject();
        ingredient.addProperty("tag", "forge:ingots/iron");
        int checked = 0;
        for (var template : dev.drimoz.materialnexus.datapack.ProcessTemplates.templates()) {
            if (!ModList.get().isLoaded(template.machine().getNamespace()) && !template.machine().getNamespace().equals("minecraft")) continue;
            String form = template.forms().isEmpty() ? "plate" : template.forms().keySet().iterator().next().name();
            int in = template.patterns().isEmpty() ? 1 : 2;
            var json = dev.drimoz.materialnexus.datapack.ProcessTemplates.fill(template, new dev.drimoz.materialnexus.datapack.ProcessTemplates.Values(
                    "iron", form, ingredient, in, 1, "minecraft:iron_ingot", "forge:ingots/iron"));
            helper.assertTrue(json.isPresent(), template.machine() + " template did not fill");
            var decoded = RecipeSources.decodeError(json.get());
            helper.assertTrue(decoded.isEmpty(), template.machine() + " template does not decode: "
                    + decoded.orElse("") + " " + json.get());
            checked++;
        }
        helper.assertTrue(checked > 0, "no template checked");
        helper.succeed();
    }

    /** MNX-028: an applied alternative becomes the canonical item when it enters the world or a container is converted. */
    @GameTest(template = "empty")
    public static void unifiedItemsAreConvertedWhenTouched(GameTestHelper helper) {
        ItemConversions.install(java.util.Map.of(ResourceLocation.withDefaultNamespace("copper_ingot"), ResourceLocation.withDefaultNamespace("iron_ingot")));
        try {
            var stack = new ItemStack(Items.COPPER_INGOT, 7);
            var dropped = helper.spawnItem(Items.COPPER_INGOT, new net.minecraft.core.BlockPos(0, 1, 0));
            helper.assertTrue(dropped.getItem().is(Items.IRON_INGOT), "dropped alternative should become canonical, got " + dropped.getItem());

            var chest = new net.minecraft.world.SimpleContainer(stack, new ItemStack(Items.GOLD_INGOT, 3));
            helper.assertTrue(ItemConversions.convert(chest) == 1, "only the alternative slot should change");
            helper.assertTrue(chest.getItem(0).is(Items.IRON_INGOT) && chest.getItem(0).getCount() == 7, "count must be kept");
            helper.assertTrue(chest.getItem(1).is(Items.GOLD_INGOT), "unrelated items are untouched");
        } finally {
            ItemConversions.install(java.util.Map.of());
        }
        helper.succeed();
    }

    /** MNX-022: the global generated pack exists on disk and is active in this world, above other packs. */
    @GameTest(template = "empty")
    public static void generatedPackIsInjectedIntoTheWorld(GameTestHelper helper) {
        var selected = helper.getLevel().getServer().getPackRepository().getSelectedIds();
        helper.assertTrue(selected.contains(GeneratedPack.PACK_ID), "generated pack is not enabled: " + selected);
        helper.assertTrue(java.nio.file.Files.exists(MnxPaths.generated().resolve(GeneratedPack.MARKER)), "generated pack marker missing");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void modLoadsWithSnapshot(GameTestHelper helper) {
        helper.assertTrue(ModList.get().isLoaded(MaterialNexus.MOD_ID), "Material Nexus is not loaded");
        helper.assertTrue(SnapshotManager.current() != null, "No active snapshot");
        helper.succeed();
    }

    /** MNX-003: discovery runs at server data load and reads the real convention tags. */
    @GameTest(template = "empty")
    public static void discoversVanillaCopperFromConventionTags(GameTestHelper helper) {
        DiscoveredMaterials discovered = SnapshotManager.current().discovered();
        MaterialId copper = new MaterialId("copper");

        helper.assertTrue(discovered.providers(copper, new FormId("ingot")).stream()
                .anyMatch(p -> p.resource().equals(ResourceLocation.withDefaultNamespace("copper_ingot"))),
                "copper/ingot should include minecraft:copper_ingot");
        helper.assertTrue(discovered.providers(copper, new FormId("raw_block")).stream()
                .anyMatch(p -> p.resource().equals(ResourceLocation.withDefaultNamespace("raw_copper_block"))),
                "forge:storage_blocks/raw_copper should map to copper/raw_block");
        helper.assertFalse(discovered.materials().containsKey(new MaterialId("raw_copper")),
                "raw_copper must not be discovered as its own material");
        // MNX-027: host-rock variants are separate forms, never duplicates of each other.
        ResourceLocation deepslateOre = ResourceLocation.withDefaultNamespace("deepslate_copper_ore");
        helper.assertTrue(discovered.providers(copper, new FormId("deepslate_ore")).stream().anyMatch(p -> p.resource().equals(deepslateOre)),
                "deepslate copper ore should be copper/deepslate_ore");
        helper.assertFalse(discovered.providers(copper, new FormId("ore")).stream().anyMatch(p -> p.resource().equals(deepslateOre)),
                "deepslate copper ore must not be in copper/ore");
        helper.succeed();
    }

    /** MNX-006: a non-operator holding a /give'd Nexus Terminal still cannot open the screen. */
    @GameTest(template = "empty")
    public static void nonOperatorIsRefusedServerSide(GameTestHelper helper) {
        // A fake player, not a mock: a mock "logs in", and installed mods (Jade, Mekanism) then try to sync to it.
        ServerPlayer player = FakePlayerFactory.getMinecraft(helper.getLevel());
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MnxItems.NEXUS_TERMINAL.get()));
        helper.assertFalse(player.hasPermissions(MaterialsCommand.PERMISSION_LEVEL), "fake player should not be an operator");
        helper.assertFalse(MaterialsCommand.tryOpen(player), "non-operator must be refused");
        helper.succeed();
    }

    /** ADR-026: the pack's real feature files are read and the rewrite decodes; here copper ore stands for an alternative. */
    @GameTest(template = "empty")
    public static void oreFeaturesFollowTheKeptOre(GameTestHelper helper) {
        var copper = net.minecraft.resources.ResourceLocation.parse("minecraft:copper_ore");
        var swap = new dev.drimoz.materialnexus.datapack.OreFeatures.Swap(copper, copper, net.minecraft.resources.ResourceLocation.parse("minecraft:iron_ore"),
                java.util.Set.of(), dev.drimoz.materialnexus.core.policy.OreGeneration.Mode.REPLACE);
        var content = dev.drimoz.materialnexus.datapack.OreFeatures.plan(helper.getLevel().getServer(), java.util.Map.of(copper, swap));
        var file = content.files().get("data/minecraft/worldgen/configured_feature/ore_copper_small.json");
        helper.assertTrue(file != null && file.toString().contains("minecraft:iron_ore") && !file.toString().contains("\"minecraft:copper_ore\""),
                "vanilla small copper ore should place the kept ore");
        helper.assertTrue(content.effects().stream().noneMatch(e -> e.kind().equals(dev.drimoz.materialnexus.datapack.OreFeatures.INVALID)),
                "every rewritten feature should decode: " + content.effects());
        helper.succeed();
    }
}
