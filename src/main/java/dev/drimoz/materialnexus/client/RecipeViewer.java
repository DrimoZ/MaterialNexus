package dev.drimoz.materialnexus.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/**
 * What the Recipes tab asks of a recipe viewer (MNX-088): draw a loaded recipe the way the viewer does, name its
 * machine, and open the viewer on an item. Material Nexus draws no recipe itself. The adapter of an installed viewer
 * (client/compat) puts itself in {@link Slot#current}; with none, the tab lists recipes without drawing them.
 */
public interface RecipeViewer {
    /** The installed viewer, or null. Set and cleared by its adapter, on the client thread. */
    final class Slot {
        public static RecipeViewer current;

        private Slot() { }
    }

    /** One recipe as the viewer lays it out. */
    interface Layout {
        int width();

        int height();

        /** The viewer's name for the machine or kind of recipe ("Crushing", "Smelting"). */
        Component title();

        void draw(GuiGraphics g, int x, int y, int mouseX, int mouseY);

        /** True when the viewer paints its own panel behind the recipe (JEI); otherwise the screen gives it one. */
        default boolean framed() { return false; }
    }

    /**
     * MNX-150: what a viewer asks of the screen: the item drawn under the pointer, so its R (recipes) and U (uses) keys
     * work on the icons of the Material Nexus screen as they do in an inventory. Filled while the screen draws.
     */
    final class Under {
        /** An item drawn this frame, in GUI pixels. */
        public record Item(ResourceLocation id, int x, int y, int size) { }

        private static final java.util.List<Item> DRAWN = new java.util.ArrayList<>();

        private Under() { }

        static void clear() { DRAWN.clear(); }

        static void add(ResourceLocation id, int x, int y, int size) { DRAWN.add(new Item(id, x, y, size)); }

        /** The item on top at this point of the open Material Nexus screen, if any. */
        public static Optional<Item> at(double x, double y) {
            if (!(net.minecraft.client.Minecraft.getInstance().screen instanceof NexusScreen)) return Optional.empty();
            for (int i = DRAWN.size() - 1; i >= 0; i--) {
                Item item = DRAWN.get(i);
                if (x >= item.x() && x < item.x() + item.size() && y >= item.y() && y < item.y() + item.size()) return Optional.of(item);
            }
            return Optional.empty();
        }
    }

    /** "JEI", "EMI". */
    String name();

    /** The layout of a recipe the game has loaded; empty when it is not loaded or the viewer cannot draw it here. */
    Optional<Layout> layout(ResourceLocation recipe);

    /** Opens the viewer on the recipes that make {@code item}. */
    void open(ResourceLocation item);

    /** MNX-150: opens the viewer on this one recipe; on the recipes of {@code item} when it cannot show that recipe alone. */
    default void openRecipe(ResourceLocation recipe, ResourceLocation item) { open(item); }
}
