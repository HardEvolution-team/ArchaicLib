package com.electrifiedded.archaiclib.flux.compat.ic2;

import com.electrifiedded.archaiclib.flux.core.CableNetwork;
import com.electrifiedded.archaiclib.flux.core.ItemPorts;
import ic2.api.item.ElectricItem;
import ic2.api.item.IElectricItem;
import ic2.api.item.ISpecialElectricItem;
import net.minecraftforge.common.MinecraftForge;

public final class IC2Compat {
    private IC2Compat() {}

    public static void init() {
        MinecraftForge.EVENT_BUS.register(new CableNetwork.Events());
        ItemPorts.add(item -> item instanceof IElectricItem || item instanceof ISpecialElectricItem, ElectricItemPort::new);
        ElectricItem.registerBackupManager(new FeItemManager());
    }
}
