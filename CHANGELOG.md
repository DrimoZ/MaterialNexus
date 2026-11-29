# Changelog

## 1.0.1 (Minecraft 26.1.2)

The screen on smaller displays: below its full width (a 1080p screen at GUI scale 3, or 1366x768 at scale 2), the
recipes could be seen but not read, and some settings could not be reached. Reported by Koynax_.

- In the Recipes tab, a click on a recipe opens it in JEI or EMI when the screen is too narrow for the inspector; the
  box next to the pointer says so.
- "Open in JEI" and that click show the one recipe, in its machine's category, instead of every recipe of the item it
  makes.
- R and U (JEI), or EMI's keys, work on every item of the screen: tables, lists, the inspector, the sorting cards.
- The Overview and the Settings scroll. On a short screen the mod priority is shown whole (it was cut to its title),
  and the last settings no longer run under the bottom bar.
- A sentence too long for its line ends in "..." and shows whole under the pointer; the material list filters are no
  longer cut ("To deci").

## 1.0.0 (Minecraft 26.1.2)

First stable build for Minecraft 26.1.2 and NeoForge 26.1.2.

- Ore generation can follow a unified ore. On an ore form, **Generation** is keep (the default: the world is untouched, mined ores are still converted), replace (the other mods' ores generate as the kept one, the same amount of ore) or remove (they stop generating, less ore); `ore_generation` in `global.json` sets it for every material (`*`) or one. The generated pack rewrites the worldgen feature files, or removes their features with a biome modifier: it takes effect at the next world load, in new chunks, and the review lists each feature, and the ores a mod generates by code, which it cannot reach. Checked in game with Occultism silver generating as copper, then removed.
- A generated feature that names a block the game does not have (the kept ore's mod removed after Apply, or a pack applied on 1.21.1) is dropped before the world loads, instead of stopping it from loading.
- The generated pack is a known pack, so a world using its ore features is not flagged "Experimental Settings".

## 0.6.0-beta.1 (Minecraft 26.1.2)

First build for Minecraft 26.1.2 and NeoForge 26.1.2 (Java 25). A beta: the 1.21.1 line stays the stable one.

- Checked in play on a world made in 26.1.2 with the content mods that have a NeoForge 26.1.2 build: Occultism, Oritech 2.0, Silent Gear, Ex Deorum, JAOPCA, Mystical Agriculture, Extended Crafting, Applied Energistics 2, Powah, Cyclic and Ender IO, with JEI and KubeJS 8. Mekanism, Create, Immersive Engineering, Modern Industrialization, Thermal and Almost Unified have no 26.1.2 build yet: their recipe formats are shipped but not checked on 26.1.2.
- Recipes written the 26.1.2 way (`"ingredient": "mod:item"`, `"#c:ingots/tin"`) are unified like the older spelling, at the places the game reads an ingredient; a tag is written `"#tag"`.
- Oritech 2.0's recipes (`itemInputs`, `itemResults`) are rewritten; its grinder template is gone, as the machine is. A recipe format can now name its input keys (`"inputs": [...]`).
- A pack applied on 1.21.1 is rewritten for 26.1.2 when the server starts, from the same choices: nothing new is decided. Its old metadata, which 26.1.2 refuses, is replaced.
- Created items are drawn from 26.1.2 item definitions, still tinted with their material's colour.
- On a dedicated server the screen stays read-only; editing is done in singleplayer or on LAN, as before.
- Not supported in this beta: EMI (no official 26.1.2 build). Not tested yet: LAN with a second player.

## 0.5.0

- Recipe formats shipped for the NeoForge 1.21.1 mods that have recipe types of their own: Tensura, Extended AE, Energized Power (all its machines), Ars Nouveau, Productive Metalworks, and the missing Mekanism painting and Modern Industrialization quarry and coke oven types. Chosen from the 295 most downloaded technology, magic and equipment mods for 1.21.1; a format only acts where its mod is installed.
- Recipe formats shipped for more mods, so their recipes are rewritten without anything to set up: Electrodynamics, Goety, Wither Storm, Meadow, Aether, Woodworks, Clayworks, Ceramics, TACZ, more Tinkers' Construct types, and Immersive Geology's mineral mixes. A format only acts where its mod is installed. A test checks that every shipped file reads and that no recipe type is claimed by two of them.
- A recipe is no longer listed as not handled because a tag, a load condition or a group is spelled like an item it unifies (`{"tag": "aether:skyroot_stick"}` next to the item `aether:skyroot_stick`). Found loading 33 more mods: 79 recipes were listed for that reason.
- Conditional recipes (`forge:conditional`, `meadow:conditional` on 1.20.1) are read through: the recipe they hold is rewritten like any other. In the 292 most downloaded technology, magic and equipment mods for 1.20.1 Forge, 395 recipes sit inside such a wrapper.
- More keys are read without a recipe format: `key` (the grid of a shaped recipe), `template`, `base` and `addition` (smithing) and `itemInput` are inputs.
- Recipe formats shipped for Voltex (`industrial_core`) and Tinkers' Construct casting and part recipes: their secondary outputs (`result2`, `byproduct`) and bare-string results are rewritten.
- A recipe format file can now `skip` a recipe type (`{"skip": ["mod:type"]}`): it is never rewritten, by format or by its keys, and is listed as not handled.

- Dusts that mods tag as grits (`c:grits/<material>`, Immersive Geology) are found as dusts of that material. Declared as data (`material_nexus/forms/common_tags.json`), so a datapack can drop it or add another folder the same way.
- Recipes of any mod are rewritten, not only those with a recipe format: without one, an item under `input(s)`, `ingredient(s)` or `inputItems` is an input and one under `output(s)`, `result(s)` or `outputItems` an output, unless the game reads the recipe otherwise (the Immersive Geology foundry now makes the kept chromium plate). Any other key is left as it is and listed. Review and apply lists these recipes apart, with their type.
- Inputs become the form's tag (`c:plates/chromium`, `c:ores/copper`) instead of the kept item, when every item of that tag is the same material, the tag holds the kept item and the game accepts both items there; otherwise the kept item, as before.

## 0.4.0

- Remove a recipe from the screen: the bin at the end of a row in the Recipes tab, or **Remove this recipe** in its inspector. Like every choice it waits for Review and apply, and the same button puts it back, before or after applying (`disabled_recipes` in `global.json`). A recipe a script makes in memory, or one Material Nexus makes from your rules, cannot be removed this way, and the screen says why.
- Your own datapacks are read, never changed: a recipe one of them replaces or switches off says which datapack does, a form's inspector says what they put in or take out of its tag, and Review and apply warns when applying would undo one of their changes.
- Preview and Apply are faster on large packs: recipe files are listed once, read once and parsed in parallel, and rewrites copy less (full Preview of the 1.21.1 dev pack from 1.9 s to 0.8 s).
- Process rules are planned in a fraction of the time: each form looks only at the recipes that make it (dev pack: 400 ms to 35 ms).
- Recipe files are read once after each reload instead of on every preview, keeping only the recipes Material Nexus can read, until the world closes (dev pack: reading 290 ms to 50 ms per preview).

## 0.3.0

- The screen is redesigned. A path at the top, a menu on the left (Overview, Materials, Forms, then Rule files and Presets under Advanced) and one bar at the bottom for what is not applied yet. Four themes.

- Overview: one sentence for the state of the pack, one main action, three figures that open the filtered list, the mod priority with labelled buttons. Reverting and resetting sit apart and ask for confirmation.

- Materials: the forms of a material in groups that fold (To decide, Not applied yet, Unified, No duplicate, Forms that can be created), and an inspector listing every item of a form with its name, its mod, how many recipes make and use it, why it is kept or left alone, and its actions as buttons.

- Review and apply is one panel in two steps: your changes, removable line by line, then the effects on the pack, grouped by what needs a look first.

- Recipes are drawn by the installed viewer, JEI or EMI: in the inspector, and next to the pointer on a recipe row or on a route of How it's made. The list is grouped by what applying does, and a replaced item is struck through next to the kept one.

- Forms grid, Sort duplicates, Scripts and Presets redrawn: a mark in every cell of the grid, candidate cards with their key while sorting, one row per script decision with its evidence, a preset shown next to your settings.

- Rule files (formerly Data): a JSON error is shown with its line and the edit cannot be kept until it reads. A tag folder no form reads yet (`c:coils/<material>`) can be declared as a form from the Untagged forms tab.

- An item is only "named after" a material it is tagged as, and a guess can be overruled: **It is the same item** makes an item left alone a candidate again (`same` in `global.json`).

- A created item is drawn with `config/materialnexus/textures/<material>_<form>.png` when the file is there, nothing to declare.

- New default drawings for created items: 25 templates redrawn so the tint reads as the material, and the double plate as a form. The previous, softer drawings stay available from the screen's Settings.

- The generated pack no longer breaks a world when a mod is removed after Apply: each recipe it writes loads only while every item it names exists.

- `/materials report` ranks the recipe types no format covers by the recipes naming a material item, so the mods worth a format are known.

- Screen settings: technical id under item names, groups open by default, reopening where the screen was left, and a smooth font (IBM Plex Sans; the game font stays the default).

## 0.2.0

- New logo.

- Forms removable as data: `"remove_folders": ["sheetmetals"]` in a forms file (`material_nexus/forms`) stops reading a convention tag folder, built-in ones included.

- `/materials report` has a Tags section: items missing their tag (what "Add missing tags" adds), recipes asking for a material tag with no item, recipes still using `forge:` tags.

- Tag edits: Shift + right click an item of a form to take it out of that form's tag (`c:ingots/tin`), or add an item by id in the Data view; written on Apply, listed in Preview, undone the same way.

- Missing tags: an option (Data view, Untagged forms tab) adds items Material Nexus knows by name pattern or alias to their convention tag (`c:ingots/tin`, and `c:ingots`) on Apply, so recipes asking for the tag accept them. Only where the pack already uses that tag; listed in Preview.

- Each script decision says where it is written ("seen in unify.js:12", Scripts view and report), found by searching the scripts for the item ids.
- Decisions found in scripts: tag entries changed in memory and, with KubeJS, recipes replaced, removed or created by scripts are read at load; the item scripts keep per form is shown (Home, new Scripts view, `/materials report`) and offered as a pending choice. Preview warns when Apply would keep another item. Lets a pack that unified with scripts move to Material Nexus and delete those scripts.

## 0.1.0 - first public version

- Discovery of material forms from convention tags and from item names (declared patterns), with variants and other materials set aside by name.
- In-game screen (`/materials`, Nexus Terminal): Home with totals, triage, mod priority and history; Materials; Forms grid with process rules; Data editor; Presets.
- Choices, mod priority, "not the same" marks and presets as pending changes, previewed before anything is written; discard per change, per material, per form or all.
- Generated datapack: tag cleanup, recipe output rewrites for vanilla and many modded recipe types (data-driven recipe formats), conversion recipes, in-world conversion of alternatives.
- Process rules: missing machine recipes generated by example or from templates, ratios enforced on request; every written recipe is decoded by the game first.
- Created items for missing forms (23 templated forms, tinted per material), or drawn with the pack's own texture or model.
- Back to default per form, material or whole pack; revert last apply; restore any of the last 20 applied states.
- Item tooltips (what an alternative becomes, the kept item), JEI / EMI hiding, Almost Unified arbitration per domain, KubeJS read-only bindings.
- `/materials report` diagnostics; English and French.
