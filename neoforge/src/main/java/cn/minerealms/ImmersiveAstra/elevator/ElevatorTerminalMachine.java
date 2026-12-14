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
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import com.lowdragmc.lowdraglib.gui.texture.ColorRectTexture;
import java.util.List;

public final class ElevatorTerminalMachine extends MultiblockControllerMachine implements IDisplayUIMachine {
    @Override public void onLoad() { super.onLoad(); ElevatorSystems.track(this); }
    @Override public void asyncCheckPattern(long period) { ElevatorFormation.schedule(this,period); }
    @Override public void onStructureFormed() {
        super.onStructureFormed();
        ElevatorRoutes.readyForPassengers(this);
    }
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
        int width=374;
        var ui=new ModularUI(width,246,this,player).background(new ColorRectTexture(0xff101b24));
        var equipment=new WidgetGroup(0,0,width,246);
        var display = new ComponentPanelWidget(17, 40, this::addDisplayText)
                .textSupplier(getLevel().isClientSide ? null : this::addDisplayText).setMaxWidthLimit(330);
        var board = new ButtonWidget(17, 166, 166, 24, click -> {
            if (!click.isRemote && player instanceof ServerPlayer server) {
                ElevatorRoutes.operate(server, this, false);
                if (server.containerMenu != server.inventoryMenu) server.closeContainer();
            }
        }).setButtonTexture(new ColorRectTexture(0xff244357), new TextTexture("astra.lift.board").setWidth(116));
        var cargo = new ButtonWidget(190, 166, 166, 24, click -> {
            if (!click.isRemote && player instanceof ServerPlayer server) ElevatorRoutes.operate(server, this, true);
        }).setButtonTexture(new ColorRectTexture(0xff244357), new TextTexture("astra.lift.cargo").setWidth(116));
        equipment.addWidget(display);
        equipment.addWidget(board);
        equipment.addWidget(cargo);
        if (layout.ground || layout.heavy) equipment.addWidget(new ButtonWidget(17, 195, 339, 24, click -> {
            if (!click.isRemote && player instanceof ServerPlayer server) ElevatorConstruction.request(server, this);
        }).setButtonTexture(new ColorRectTexture(0xff244357), new TextTexture(layout.ground
                ? layout.heavy ? "astra.lift.ground" : "astra.lift.walkways" : "astra.lift.deck").setWidth(241)));

        var console=new LiftConsole(player,this,layout.heavy) {
            @Override List<Row> snapshot(ServerPlayer actor, ElevatorTerminalMachine terminal) {
                return ElevatorRoutes.schedule(actor,terminal).stream().map(r -> new Row(r.lane(),r.up(),r.remaining(),r.duration(),
                        r.countdown(),r.seats(),r.occupied(),r.reserved(),r.automatic(),r.tier(),r.energy(),r.names())).toList();
            }
            @Override void act(ServerPlayer actor, ElevatorTerminalMachine terminal, int lane, int action) {
                ElevatorRoutes.scheduleAction(actor,terminal,lane,action);
            }
            @Override public void readUpdateInfo(int id, net.minecraft.network.RegistryFriendlyByteBuf buffer) {
                if(id==67) update(buffer); else super.readUpdateInfo(id,buffer);
            }
            @Override public void handleClientAction(int id, net.minecraft.network.RegistryFriendlyByteBuf buffer) {
                if(id==68) command(buffer); else super.handleClientAction(id,buffer);
            }
        };
        equipment.setVisible(false);
        ui.widget(equipment).widget(console);
        for(int i=0;i<2;i++) {
            boolean dispatch=i==0;
            ui.widget(new ButtonWidget(7+181*i,5,179,21,click->{
                if(click.isRemote) {
                    equipment.setVisible(!dispatch);
                    equipment.setActive(!dispatch);
                    console.setVisible(dispatch);
                    console.setActive(dispatch);
                }
            }).setButtonTexture(new ColorRectTexture(dispatch?0xff175a62:0xff263f52),
                    new TextTexture(dispatch?"ia.lift.board.tab":"ia.lift.board.equipment").setWidth(172).setColor(0xffe2f8ff))
                    .setHoverTexture(new ColorRectTexture(0x447effee)));
        }
        return ui;
    }
}
