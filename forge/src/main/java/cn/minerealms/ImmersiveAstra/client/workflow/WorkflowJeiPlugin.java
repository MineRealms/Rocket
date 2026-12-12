package cn.minerealms.ImmersiveAstra.client.workflow;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.forge.ForgeTypes;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.gui.handlers.IGuiProperties;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Discovered by JEI on the client. The editor uses no JEI classes on its own. */
@JeiPlugin
public final class WorkflowJeiPlugin implements IModPlugin {
    @Override public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("immersiveastra", "workflow");
    }

    @Override public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGuiScreenHandler(WorkflowScreen.class, screen -> new Bounds(screen.editorBounds(), screen));
        registration.addGhostIngredientHandler(WorkflowScreen.class, new IGhostIngredientHandler<>() {
            @Override public <I> List<Target<I>> getTargetsTyped(WorkflowScreen screen, ITypedIngredient<I> typed, boolean doStart) {
                var slot = screen.ingredientTarget();
                if (slot == null) return List.of();
                WorkflowIngredient ingredient = typed.getItemStack().map(WorkflowIngredient::from)
                        .orElseGet(() -> typed.getIngredient(ForgeTypes.FLUID_STACK).map(WorkflowIngredient::from).orElse(null));
                if (ingredient == null) return List.of();
                return List.of(new Target<I>() {
                    @Override public Rect2i getArea() { return slot.area(); }
                    @Override public void accept(I ignored) { screen.acceptIngredient(slot, ingredient); }
                });
            }

            @Override public void onComplete() {}
        });
    }

    private record Bounds(Rect2i rect, WorkflowScreen screen) implements IGuiProperties {
        @Override public Class<? extends Screen> getScreenClass() { return WorkflowScreen.class; }
        @Override public int getGuiLeft() { return rect.getX(); }
        @Override public int getGuiTop() { return rect.getY(); }
        @Override public int getGuiXSize() { return rect.getWidth(); }
        @Override public int getGuiYSize() { return rect.getHeight(); }
        @Override public int getScreenWidth() { return screen.width; }
        @Override public int getScreenHeight() { return screen.height; }
    }
}
