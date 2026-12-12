package cn.minerealms.ImmersiveAstra.elevator;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.network.chat.Component;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.texture.TextTexture;
import com.lowdragmc.lowdraglib.gui.widget.ButtonWidget;
import com.lowdragmc.lowdraglib.gui.widget.ComponentPanelWidget;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import java.util.List;

public final class ElevatorTerminalMachine extends MultiblockControllerMachine implements IDisplayUIMachine {
    @Override public void onLoad() { super.onLoad(); ElevatorSystems.track(this); }
    private static final ManagedFieldHolder FIELDS =
            new ManagedFieldHolder(ElevatorTerminalMachine.class, MultiblockControllerMachine.MANAGED_FIELD_HOLDER);
    final ElevatorTerminalLayout layout;

    ElevatorTerminalMachine(IMachineBlockEntity holder, ElevatorTerminalLayout layout) {
        super(holder);
        this.layout = layout;
    }

    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    public boolean relayActive() { return isFormed(); }

    @Override public void addDisplayText(List<Component> text) {
        if (!isFormed()) {
            text.add(Component.translatable("gtceu.multiblock.invalid_structure"));
            return;
        }
        ElevatorRoutes.status(this, text);
        ElevatorConstruction.status(this, text);
        text.add(Component.translatable("astra.lift.operate"));
    }

    @Override public ModularUI createUI(Player player) {
        var display = new ComponentPanelWidget(10, 12, this::addDisplayText)
                .textSupplier(getLevel().isClientSide ? null : this::addDisplayText).setMaxWidthLimit(250);
        var board = new ButtonWidget(10, 108, 123, 24, click -> {
            if (!click.isRemote && player instanceof ServerPlayer server) {
                ElevatorRoutes.operate(server, this, false);
                server.closeContainer();
            }
        }).setButtonTexture(GuiTextures.BUTTON, new TextTexture("astra.lift.board").setWidth(116));
        var cargo = new ButtonWidget(137, 108, 123, 24, click -> {
            if (!click.isRemote && player instanceof ServerPlayer server) ElevatorRoutes.operate(server, this, true);
        }).setButtonTexture(GuiTextures.BUTTON, new TextTexture("astra.lift.cargo").setWidth(116));
        var ui = new ModularUI(270, 171, this, player).background(GuiTextures.BACKGROUND)
                .widget(display).widget(board).widget(cargo);
        if (layout.ground || layout.heavy) ui.widget(new ButtonWidget(10, 136, 250, 24, click -> {
            if (!click.isRemote && player instanceof ServerPlayer server) ElevatorConstruction.request(server, this);
        }).setButtonTexture(GuiTextures.BUTTON, new TextTexture(layout.ground
                ? layout.heavy ? "astra.lift.ground" : "astra.lift.walkways" : "astra.lift.deck").setWidth(241)));
        return ui;
    }
}
