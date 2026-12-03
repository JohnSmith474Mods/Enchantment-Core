package johnsmith.enchantmentcore.api.client.designer;

import java.util.function.Supplier;

import johnsmith.configoverhauled.api.client.gui.RenderableIcon;
import johnsmith.configoverhauled.api.client.gui.SafeIconRenderer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

/**
 * Lightweight 16x16 icon descriptor used across outline tree nodes, header cards,
 * documentation banners, and curated editor lists.
 */
@FunctionalInterface
public interface EditorIcon {

    EditorIcon EMPTY = (gui, x, y) -> {};

    /**
     * Renders this icon at the given 16x16 screen-space top-left origin.
     */
    void render(GuiGraphicsExtractor gui, int x, int y);

    /**
     * Renders this 16x16 icon scaled by {@code scale} (e.g. {@code 1.5F} for Config Overhauled's 24x24 boxes).
     */
    default void renderScaled(GuiGraphicsExtractor gui, int x, int y, float scale) {
        if (isEmpty()) return;
        if (Math.abs(scale - 1.0F) < 0.001F) {
            render(gui, x, y);
            return;
        }
        gui.pose().pushMatrix();
        gui.pose().translate(x, y);
        gui.pose().scale(scale, scale);
        render(gui, 0, 0);
        gui.pose().popMatrix();
    }

    default boolean isEmpty() {
        return this == EMPTY;
    }

    /**
     * Renders a vanilla or modded {@link ItemLike} at 16x16 scale using Config Overhauled's safe renderer.
     */
    static EditorIcon ofItem(ItemLike item) {
        if (item == null) return EMPTY;
        Supplier<RenderableIcon> cached = memoize(() -> SafeIconRenderer.ofItem(item.asItem(), 1.0F));
        return (gui, x, y) -> {
            RenderableIcon icon = cached.get();
            if (icon != null) {
                icon.render(gui, x, y);
            }
        };
    }

    /**
     * Renders a dynamically supplied {@link ItemStack} at 16x16 scale.
     */
    static EditorIcon ofItemStack(Supplier<ItemStack> stackSupplier) {
        if (stackSupplier == null) return EMPTY;
        return (gui, x, y) -> {
            ItemStack stack = stackSupplier.get();
            if (stack != null && !stack.isEmpty()) {
                gui.item(stack, x, y);
            }
        };
    }

    /**
     * Renders a cycling icon representing all items in the given {@link TagKey}.
     */
    static EditorIcon ofItemTag(TagKey<Item> tagKey) {
        if (tagKey == null) return EMPTY;
        Supplier<RenderableIcon> cached = memoize(() -> SafeIconRenderer.ofItemTag(tagKey, 1.0F, 1200L));
        return (gui, x, y) -> {
            RenderableIcon icon = cached.get();
            if (icon != null) {
                icon.render(gui, x, y);
            }
        };
    }

    /**
     * Renders a 16x16 GUI texture PNG at the given position.
     */
    static EditorIcon ofTexture(Identifier texture) {
        if (texture == null) return EMPTY;
        return (gui, x, y) -> gui.blit(
                RenderPipelines.GUI_TEXTURED,
                texture,
                x, y,
                0.0F, 0.0F,
                16, 16,
                16, 16,
                16, 16,
                0xFFFFFFFF
        );
    }

    /**
     * Wraps a lazy Config Overhauled {@link RenderableIcon}.
     */
    static EditorIcon ofRenderable(Supplier<RenderableIcon> iconSupplier) {
        if (iconSupplier == null) return EMPTY;
        Supplier<RenderableIcon> cached = memoize(iconSupplier);
        return (gui, x, y) -> {
            RenderableIcon icon = cached.get();
            if (icon != null) {
                icon.render(gui, x, y);
            }
        };
    }

    private static <T> Supplier<T> memoize(Supplier<T> delegate) {
        return new Supplier<>() {
            private boolean init;
            private T value;

            @Override
            public T get() {
                if (!this.init) {
                    this.value = delegate.get();
                    this.init = true;
                }
                return this.value;
            }
        };
    }
}
