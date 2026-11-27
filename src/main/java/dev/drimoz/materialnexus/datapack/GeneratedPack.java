package dev.drimoz.materialnexus.datapack;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The generated datapack (ADR-007): build output in {@code config/materialnexus/generated/},
 * overwritten as a whole, injected into every world at the top of the pack list.
 */
public final class GeneratedPack {
    public static final String PACK_ID = "materialnexus_generated";
    /** Tags of the items created for missing forms (MNX-039), rebuilt from the registered items at every pack scan. */
    public static final String ITEMS_PACK_ID = "materialnexus_items";
    public static final String MARKER = "_GENERATED_DO_NOT_EDIT";
    public static final String MANIFEST = "manifest.json";
    private static final Logger LOGGER = LogUtils.getLogger();

    private GeneratedPack() { }

    public static void onAddPackFinders(AddPackFindersEvent event) {
        Path items = MnxPaths.root().resolve("created_items");
        if (event.getPackType() == PackType.CLIENT_RESOURCES) {
            // MNX-039: the created items' models live in the same pack, so the client loads it as a resource pack too.
            if (prepareItems(items)) add(event, ITEMS_PACK_ID, items, PackType.CLIENT_RESOURCES);
            // MNX-107: the templates as drawn, before their levels were stretched; off unless the player picks it.
            event.addPackFinders(net.minecraft.resources.Identifier.fromNamespaceAndPath("materialnexus", "resourcepacks/soft_templates"),
                    PackType.CLIENT_RESOURCES, Component.translatable("materialnexus.pack.soft_templates"), PackSource.BUILT_IN,
                    false, Pack.Position.TOP);
            return;
        }
        if (event.getPackType() != PackType.SERVER_DATA) return;
        Path dir = MnxPaths.generated();
        try {
            if (!isOurs(dir)) {
                LOGGER.warn("{} exists but was not created by Material Nexus; it is left untouched and not loaded", dir);
            } else {
                // MNX-142: a pack of another game version with nothing applied is just rewritten empty; one with changes waits for
                // the server (rewriteIfStale), as its recipes have to be read again.
                if (!Files.exists(dir.resolve(MARKER)) || (writtenForAnotherVersion(dir) && PackContent.readManifest(dir).isEmpty())) {
                    write(dir, Map.of(), new JsonArray());
                }
                add(event, PACK_ID, dir);
            }
        } catch (IOException e) {
            LOGGER.error("Could not prepare the Material Nexus generated pack", e);
        }
        if (prepareItems(items)) add(event, ITEMS_PACK_ID, items);
        // MNX-046: in-game edits of Material Nexus data, a plain user-owned datapack under policies/.
        try {
            EditableData.ensurePack(EditableData.userPack());
            add(event, EditableData.USER_PACK_ID, EditableData.userPack());
        } catch (IOException e) {
            LOGGER.error("Could not prepare the Material Nexus edits pack", e);
        }
    }

    /**
     * One convention tag file per created item's tag (the items are registered, so plain values), and one item model
     * per item, parented to its form's template (or using the entry's own texture): the game finds a model for every
     * item and logs no warning. A resource pack above this one can replace any of these models.
     * MNX-091: a texture dropped as {@code config/materialnexus/textures/<material>_<form>.png} is used with nothing declared.
     */
    /**
     * MNX-137: 26.1 draws an item from its definition. A template is tinted on layer 1 with the material colour (the
     * {@code materialnexus:material} tint, client side); an item with its own texture keeps its colours.
     */
    private static JsonObject itemDefinition(net.minecraft.resources.Identifier id, boolean ownTexture) {
        JsonObject model = new JsonObject();
        model.addProperty("type", "minecraft:model");
        model.addProperty("model", id.getNamespace() + ":item/" + id.getPath());
        if (!ownTexture) {
            JsonArray tints = new JsonArray();
            JsonObject untinted = new JsonObject();
            untinted.addProperty("type", "minecraft:constant");
            untinted.addProperty("value", -1);
            tints.add(untinted);
            JsonObject material = new JsonObject();
            material.addProperty("type", "materialnexus:material");
            tints.add(material);
            model.add("tints", tints);
        }
        JsonObject definition = new JsonObject();
        definition.add("model", model);
        return definition;
    }

    private static Map<String, JsonElement> createdItemFiles() {
        Map<String, JsonObject> files = new java.util.TreeMap<>();
        for (var item : dev.drimoz.materialnexus.registry.MnxItems.CREATED) {
            var entry = item.get().entry();
            JsonObject model = new JsonObject();
            if (entry.texture().isPresent()) {
                // MNX-073: the pack's own texture, on layer 0, which is never tinted.
                model.addProperty("parent", "minecraft:item/generated");
                JsonObject textures = new JsonObject();
                textures.addProperty("layer0", entry.texture().get().toString());
                model.add("textures", textures);
            } else if (Files.isRegularFile(droppedTexture(item.getId()))) {
                // Copied into this pack next to the model (createdItemTextures), drawn as it is.
                model.addProperty("parent", "minecraft:item/generated");
                JsonObject textures = new JsonObject();
                textures.addProperty("layer0", item.getId().getNamespace() + ":item/" + item.getId().getPath());
                model.add("textures", textures);
            } else {
                model.addProperty("parent", "materialnexus:item/template_" + entry.form().name());
            }
            files.put("assets/" + item.getId().getNamespace() + "/models/item/" + item.getId().getPath() + ".json", model);
            files.put("assets/" + item.getId().getNamespace() + "/items/" + item.getId().getPath() + ".json",
                    itemDefinition(item.getId(), model.has("textures")));
        }
        for (var item : dev.drimoz.materialnexus.registry.MnxItems.CREATED) {
            var tag = item.get().entry().tag();
            files.computeIfAbsent("data/" + tag.getNamespace() + "/tags/item/" + tag.getPath() + ".json", p -> {
                JsonObject file = new JsonObject();
                file.addProperty("replace", false);
                file.add("values", new JsonArray());
                return file;
            }).getAsJsonArray("values").add(item.getId().toString());
        }
        return Map.copyOf(files);
    }

    private static Path droppedTexture(net.minecraft.resources.Identifier item) {
        return MnxPaths.root().resolve("textures").resolve(item.getPath() + ".png");
    }

    /** MNX-091: pack path to the file the player dropped, for the created items that have one and no texture of their own in items.json. */
    private static Map<String, Path> createdItemTextures() {
        Map<String, Path> textures = new java.util.TreeMap<>();
        for (var item : dev.drimoz.materialnexus.registry.MnxItems.CREATED) {
            Path dropped = droppedTexture(item.getId());
            if (item.get().entry().texture().isEmpty() && Files.isRegularFile(dropped)) {
                textures.put("assets/" + item.getId().getNamespace() + "/textures/item/" + item.getId().getPath() + ".png", dropped);
            }
        }
        return textures;
    }

    /**
     * The created items pack, rewritten only when its content changed: rewriting replaces the folder, which Windows
     * refuses while anything holds a file in it (seen as AccessDeniedException on the rename). If writing fails, the
     * pack already on disk is still used. True when there is a pack to load.
     */
    private static boolean prepareItems(Path items) {
        try {
            if (!isOurs(items)) {
                LOGGER.warn("{} exists but was not created by Material Nexus; it is left untouched and not loaded", items);
                return false;
            }
            Map<String, JsonElement> files = createdItemFiles();
            Map<String, Path> textures = createdItemTextures();
            if (!sameContent(items, files, textures)) {
                write(items, files, new JsonArray());
                for (var texture : textures.entrySet()) {
                    Path target = items.resolve(texture.getKey());
                    Files.createDirectories(target.getParent());
                    Files.copy(texture.getValue(), target);
                }
            }
        } catch (IOException e) {
            LOGGER.error("Could not update the Material Nexus created items pack; using the one on disk", e);
        }
        return Files.exists(items.resolve(MARKER));
    }

    /** True when {@code dir} holds exactly these data/assets files with this content. */
    private static boolean sameContent(Path dir, Map<String, JsonElement> files, Map<String, Path> textures) throws IOException {
        if (!Files.exists(dir.resolve(MARKER))) return false;
        var gson = new GsonBuilder().setPrettyPrinting().create();
        // MNX-142: metadata of another game version is rewritten even when the items are the same.
        Path meta = dir.resolve("pack.mcmeta");
        if (!Files.isRegularFile(meta) || !Files.readString(meta, StandardCharsets.UTF_8).equals(gson.toJson(packMeta()))) return false;
        for (var e : files.entrySet()) {
            Path file = dir.resolve(e.getKey());
            if (!Files.isRegularFile(file) || !Files.readString(file, StandardCharsets.UTF_8).equals(gson.toJson(e.getValue()))) return false;
        }
        for (var e : textures.entrySet()) {
            Path file = dir.resolve(e.getKey());
            if (!Files.isRegularFile(file) || Files.mismatch(file, e.getValue()) != -1) return false;
        }
        long onDisk = 0;
        for (String root : new String[] {"data", "assets"}) {
            Path r = dir.resolve(root);
            if (!Files.isDirectory(r)) continue;
            try (Stream<Path> walk = Files.walk(r)) {
                onDisk += walk.filter(Files::isRegularFile).count();
            }
        }
        return onDisk == files.size() + textures.size();
    }

    private static void add(AddPackFindersEvent event, String id, Path dir) {
        add(event, id, dir, PackType.SERVER_DATA);
    }

    private static void add(AddPackFindersEvent event, String id, Path dir, PackType type) {
        // A known pack: its registry entries (ore features, biome modifier: ADR-026) are stable, so a world using them is not
        // flagged "Experimental Settings". None of them is a synced registry, so the client never reads them from its own copy.
        var known = new net.minecraft.server.packs.repository.KnownPack("materialnexus", id, net.neoforged.fml.ModList.get()
                .getModContainerById("materialnexus").map(c -> c.getModInfo().getVersion().toString()).orElse("0"));
        var info = new PackLocationInfo(id, Component.translatable("materialnexus.pack.generated"), PackSource.BUILT_IN, Optional.of(known));
        // Read at each repository reload (MNX-142): a pack rewritten after startup is picked up by the next reload.
        event.addRepositorySource(consumer -> {
            if (id.equals(PACK_ID)) {
                // ADR-026: no generated feature may name a block or feature this game lacks, or the world would not load.
                for (String stale : OreFeatures.pruneStale(dir, net.minecraft.core.registries.BuiltInRegistries.BLOCK::containsKey,
                        ns -> ns.equals("minecraft") || net.neoforged.fml.ModList.get().isLoaded(ns))) {
                    LOGGER.warn("Material Nexus dropped {} from the generated pack: it names a block or feature this game does not have (apply again)", stale);
                }
            }
            Pack pack = Pack.readMetaAndCreate(info, new PathPackResources.PathResourcesSupplier(dir), type,
                    new PackSelectionConfig(true, Pack.Position.TOP, false));
            if (pack != null) consumer.accept(pack);
        });
    }

    /**
     * Replaces the whole pack with {@code files} (pack-relative path to JSON) and a manifest of
     * {@code changes}. Refuses to delete a folder Material Nexus did not create.
     */
    public static void write(Path dir, Map<String, JsonElement> files, JsonArray changes) throws IOException {
        if (!isOurs(dir)) throw new IOException("Refusing to overwrite " + dir + ": it has no " + MARKER + " marker");
        Path tmp = dir.resolveSibling(dir.getFileName() + ".tmp");
        deleteRecursively(tmp);
        Files.createDirectories(tmp);

        Files.writeString(tmp.resolve(MARKER), "Generated by Material Nexus from config/materialnexus/policies/. Edits here are overwritten.\n");
        writeJson(tmp.resolve("pack.mcmeta"), packMeta());
        JsonObject manifest = new JsonObject();
        manifest.addProperty("format", 1);
        manifest.addProperty("minecraft", net.minecraft.SharedConstants.getCurrentVersion().id());
        manifest.add("changes", changes);
        writeJson(tmp.resolve(MANIFEST), manifest);
        for (var entry : files.entrySet()) {
            Path target = tmp.resolve(entry.getKey()).normalize();
            if (!target.startsWith(tmp)) throw new IOException("Generated path escapes the pack: " + entry.getKey());
            Files.createDirectories(target.getParent());
            writeJson(target, entry.getValue());
        }

        // ponytail: delete-then-move is not atomic; a crash in between leaves no pack, and the next
        // startup writes an empty one. Upgrade to a rename-swap if that window ever matters.
        deleteRecursively(dir);
        Files.move(tmp, dir);
    }

    /**
     * MNX-142: the pack was written by another game version (any pack from before 26.1.2, whose manifest names none): its
     * metadata and recipes may no longer load, so it is rewritten from the same policy files, which decides nothing new.
     */
    public static boolean writtenForAnotherVersion(Path dir) throws IOException {
        Path manifest = dir.resolve(MANIFEST);
        if (!Files.isRegularFile(manifest)) return false;
        var written = com.google.gson.JsonParser.parseString(Files.readString(manifest, StandardCharsets.UTF_8)).getAsJsonObject().get("minecraft");
        return written == null || !written.getAsString().equals(net.minecraft.SharedConstants.getCurrentVersion().id());
    }

    /** True if MNX may manage this folder: absent, empty, or carrying our marker. */
    static boolean isOurs(Path dir) throws IOException {
        if (!Files.exists(dir) || Files.exists(dir.resolve(MARKER))) return true;
        try (Stream<Path> entries = Files.list(dir)) {
            return entries.findAny().isEmpty();
        }
    }

    private static JsonObject packMeta() {
        JsonObject description = new JsonObject();
        description.addProperty("translate", "materialnexus.pack.generated");
        JsonObject pack = new JsonObject();
        pack.add("description", description);
        // The created items pack is also a resource pack, whose format number differs: from 82, above the last data (81)
        // and resource (64) formats that needed the old fields, both current formats are in range.
        pack.addProperty("min_format", 82);
        pack.addProperty("max_format", 1000);
        JsonObject root = new JsonObject();
        root.add("pack", pack);
        return root;
    }

    private static void writeJson(Path file, JsonElement json) throws IOException {
        Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(json), StandardCharsets.UTF_8);
    }

    private static void deleteRecursively(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
        }
    }
}
