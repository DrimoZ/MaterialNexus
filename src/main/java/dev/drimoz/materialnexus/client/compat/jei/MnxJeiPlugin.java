package dev.drimoz.materialnexus.client.compat.jei;

import dev.drimoz.materialnexus.MaterialNexus;
import dev.drimoz.materialnexus.client.RecipeViewer;
import dev.drimoz.materialnexus.client.UnifiedItemsClient;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * JEI adapter (MNX-013): hides the alternatives of the applied unification and shows them again if a
 * revert brings them back. Only JEI instantiates this class, so nothing here loads when JEI is absent.
 */
@JeiPlugin
public final class MnxJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(MaterialNexus.MOD_ID, "jei");

    private IJeiRuntime runtime;
    /** What this runtime currently hides; a new runtime (JEI restarts on reload) starts with nothing hidden. */
    private final Set<ResourceLocation> hidden = new HashSet<>();
    private boolean subscribed;
    private Viewer viewer;

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    /**
     * MNX-150: R and U on an icon of the Material Nexus screen open JEI on that item, as they do in an inventory. The
     * two-argument method is the one every JEI version calls (the newer one falls back to it).
     */
    @Override
    public void registerGuiHandlers(mezz.jei.api.registration.IGuiHandlerRegistration registration) {
        // JEI answers R and U only on a screen it has properties for. The whole screen is the GUI, so JEI keeps its
        // ingredient list and bookmarks off it (no room beside it) and only reads the item under the pointer.
        registration.addGuiScreenHandler(dev.drimoz.materialnexus.client.NexusScreen.class, screen -> new mezz.jei.api.gui.handlers.IGuiProperties() {
            @Override public Class<? extends net.minecraft.client.gui.screens.Screen> screenClass() { return dev.drimoz.materialnexus.client.NexusScreen.class; }
            @Override public int guiLeft() { return 0; }
            @Override public int guiTop() { return 0; }
            @Override public int guiXSize() { return screen.width; }
            @Override public int guiYSize() { return screen.height; }
            @Override public int screenWidth() { return screen.width; }
            @Override public int screenHeight() { return screen.height; }
        });
        registration.addGlobalGuiHandler(new mezz.jei.api.gui.handlers.IGlobalGuiHandler() {
            @Override
            @SuppressWarnings("deprecation")
            public java.util.Optional<mezz.jei.api.runtime.IClickableIngredient<?>> getClickableIngredientUnderMouse(double mouseX, double mouseY) {
                if (runtime == null) return java.util.Optional.empty();
                return RecipeViewer.Under.at(mouseX, mouseY).flatMap(under -> BuiltInRegistries.ITEM.getOptional(under.id())
                        .flatMap(item -> runtime.getIngredientManager().createTypedIngredient(VanillaTypes.ITEM_STACK, new ItemStack(item)))
                        .map(typed -> new mezz.jei.api.runtime.IClickableIngredient<ItemStack>() {
                            @Override public mezz.jei.api.ingredients.ITypedIngredient<ItemStack> getTypedIngredient() { return typed; }
                            @Override public net.minecraft.client.renderer.Rect2i getArea() { return new net.minecraft.client.renderer.Rect2i(under.x(), under.y(), under.size(), under.size()); }
                        }));
            }
        });
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
        hidden.clear();
        // MNX-088: the Recipes tab asks this adapter to draw recipes the way JEI does.
        viewer = new Viewer(jeiRuntime);
        // With EMI installed too, EMI is the viewer the player sees: it keeps the slot.
        if (RecipeViewer.Slot.current == null || RecipeViewer.Slot.current.name().equals(viewer.name())) RecipeViewer.Slot.current = viewer;
        if (!subscribed) {
            UnifiedItemsClient.subscribe(this::apply);
            subscribed = true;
        }
        apply(UnifiedItemsClient.alternatives());
    }

    @Override
    public void onRuntimeUnavailable() {
        if (RecipeViewer.Slot.current == viewer) RecipeViewer.Slot.current = null;
        viewer = null;
        runtime = null;
        hidden.clear();
    }

    private void apply(Set<ResourceLocation> alternatives) {
        if (runtime == null) return;
        Set<ResourceLocation> show = new HashSet<>(hidden);
        show.removeAll(alternatives);
        Set<ResourceLocation> hide = new HashSet<>(alternatives);
        hide.removeAll(hidden);
        if (!show.isEmpty()) runtime.getIngredientManager().addIngredientsAtRuntime(VanillaTypes.ITEM_STACK, stacks(show));
        if (!hide.isEmpty()) runtime.getIngredientManager().removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, stacks(hide));
        hidden.removeAll(show);
        hidden.addAll(hide);
    }

    private static List<ItemStack> stacks(Set<ResourceLocation> ids) {
        return ids.stream().flatMap(id -> BuiltInRegistries.ITEM.getOptional(id).stream()).map(ItemStack::new).toList();
    }

    /** JEI as the drawer of recipes (MNX-088): the layout of a loaded recipe, found in the category that holds it. */
    private static final class Viewer implements RecipeViewer {
        private final IJeiRuntime runtime;
        private final java.util.Map<ResourceLocation, java.util.Optional<Layout>> cache = new java.util.HashMap<>();

        Viewer(IJeiRuntime runtime) {
            this.runtime = runtime;
        }

        @Override
        public String name() { return "JEI"; }

        @Override
        public java.util.Optional<Layout> layout(ResourceLocation recipe) {
            return cache.computeIfAbsent(recipe, this::find);
        }

        private java.util.Optional<Layout> find(ResourceLocation id) {
            var level = net.minecraft.client.Minecraft.getInstance().level;
            if (level == null) return java.util.Optional.empty();
            var holder = level.getRecipeManager().byKey(id);
            if (holder.isEmpty()) return java.util.Optional.empty();
            var focus = runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup();
            for (mezz.jei.api.recipe.category.IRecipeCategory<?> category : runtime.getRecipeManager().createRecipeCategoryLookup().get().toList()) {
                java.util.Optional<Layout> layout = in(category, holder.get(), focus);
                if (layout.isPresent()) return layout;
            }
            return java.util.Optional.empty();
        }

        /** A category takes the recipe holder or the recipe itself; the recipe must be one it has registered. */
        private <T> java.util.Optional<Layout> in(mezz.jei.api.recipe.category.IRecipeCategory<T> category, net.minecraft.world.item.crafting.RecipeHolder<?> holder,
                                                  mezz.jei.api.recipe.IFocusGroup focus) {
            try {
                T recipe = registered(category, holder);
                if (recipe == null) return java.util.Optional.empty();
                return runtime.getRecipeManager().createRecipeLayoutDrawable(category, recipe, focus).map(drawable -> new Layout() {
                    @Override public int width() { return drawable.getRect().getWidth(); }
                    @Override public int height() { return drawable.getRect().getHeight(); }
                    @Override public net.minecraft.network.chat.Component title() { return category.getTitle(); }
                    @Override public boolean framed() { return true; }

                    @Override
                    public void draw(net.minecraft.client.gui.GuiGraphics g, int x, int y, int mouseX, int mouseY) {
                        drawable.setPosition(x, y);
                        drawable.drawRecipe(g, mouseX, mouseY);
                        drawable.drawOverlays(g, mouseX, mouseY);
                    }
                });
            } catch (RuntimeException e) {
                // A category that cannot lay this recipe out is simply not the one.
                return java.util.Optional.empty();
            }
        }

        /** The recipe as this category registered it (the holder or the recipe itself), or null when it is not one of its. */
        private <T> T registered(mezz.jei.api.recipe.category.IRecipeCategory<T> category, net.minecraft.world.item.crafting.RecipeHolder<?> holder) {
            Class<? extends T> type = category.getRecipeType().getRecipeClass();
            Object candidate = type.isInstance(holder) ? holder : type.isInstance(holder.value()) ? holder.value() : null;
            if (candidate == null) return null;
            T recipe = type.cast(candidate);
            return runtime.getRecipeManager().createRecipeLookup(category.getRecipeType()).get().anyMatch(r -> r == recipe || r.equals(recipe)) ? recipe : null;
        }

        /** MNX-150: JEI on this one recipe, in the category that holds it, rather than on every recipe of its output. */
        @Override
        public void openRecipe(ResourceLocation id, ResourceLocation item) {
            var level = net.minecraft.client.Minecraft.getInstance().level;
            var holder = level == null ? java.util.Optional.<net.minecraft.world.item.crafting.RecipeHolder<?>>empty() : level.getRecipeManager().byKey(id);
            if (holder.isPresent()) {
                for (mezz.jei.api.recipe.category.IRecipeCategory<?> category : runtime.getRecipeManager().createRecipeCategoryLookup().get().toList()) {
                    if (show(category, holder.get())) return;
                }
            }
            open(item);
        }

        private <T> boolean show(mezz.jei.api.recipe.category.IRecipeCategory<T> category, net.minecraft.world.item.crafting.RecipeHolder<?> holder) {
            try {
                T recipe = registered(category, holder);
                if (recipe == null) return false;
                runtime.getRecipesGui().showRecipes(category, List.of(recipe), List.of());
                return true;
            } catch (RuntimeException e) {
                return false;
            }
        }

        @Override
        public void open(ResourceLocation item) {
            BuiltInRegistries.ITEM.getOptional(item).ifPresent(i -> runtime.getRecipesGui().show(runtime.getJeiHelpers().getFocusFactory()
                    .createFocus(mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, new ItemStack(i))));
        }
    }
}
