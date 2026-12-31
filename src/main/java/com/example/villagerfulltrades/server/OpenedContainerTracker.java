package com.example.villagerfulltrades.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Tracks storage containers opened by each player and resolves them lazily when paying.
 * Only loaded containers in loaded chunks are resolved; unloaded or removed containers are skipped.
 */
public final class OpenedContainerTracker {
    public static final int MAX_TRACKED_CONTAINERS = 256;
    private static final String NBT_KEY = "VftOpenedContainers";

    private OpenedContainerTracker() {
    }

    private static VftOpenedContainers data(ServerPlayer player) {
        return ((VftPlayerContainerAccess) player).vftOpenedContainers();
    }

    private static boolean isStorage(Container container) {
        return container instanceof ChestBlockEntity
                || container instanceof BarrelBlockEntity
                || container instanceof ShulkerBoxBlockEntity;
    }

    // ------------------------------------------------------------------
    // Recording
    // ------------------------------------------------------------------

    /** Called right after ServerPlayer.openMenu(): inspects the opened menu's slot-backed containers. */
    public static void recordOpened(ServerPlayer player) {
        AbstractContainerMenu menu = player.containerMenu;
        if (menu == null) {
            return;
        }
        Set<Container> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        VftOpenedContainers data = data(player);
        for (Slot slot : menu.slots) {
            collectStorage(slot.container, player, seen, data);
        }
    }

    private static void collectStorage(Container container, ServerPlayer player, Set<Container> seen, VftOpenedContainers data) {
        if (container == null || !seen.add(container)) {
            return;
        }
        if (container instanceof VftCompoundAccess compound) {
            collectStorage(compound.vftFirstContainer(), player, seen, data);
            collectStorage(compound.vftSecondContainer(), player, seen, data);
            return;
        }
        if (!isStorage(container) || !(container instanceof BlockEntity blockEntity)) {
            return;
        }
        if (!(blockEntity.getLevel() instanceof ServerLevel level)) {
            return;
        }
        data.add(level.dimension().identifier().toString(), blockEntity.getBlockPos());
    }

    // ------------------------------------------------------------------
    // Resolution for payment
    // ------------------------------------------------------------------

    /** Resolves this player's opened storage containers that still exist and are loaded, newest first. */
    public static List<Container> containersFor(ServerPlayer player) {
        VftOpenedContainers data = data(player);
        if (data.refs.isEmpty()) {
            return List.of();
        }
        List<VftOpenedContainers.Ref> snapshot = new ArrayList<>(data.refs.values());
        List<Container> out = new ArrayList<>();
        Set<Container> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int i = snapshot.size() - 1; i >= 0; i--) {
            VftOpenedContainers.Ref ref = snapshot.get(i);
            ServerLevel level = findLevel(player, ref.dimension);
            if (level == null || !level.isLoaded(ref.pos)) {
                continue;
            }
            BlockEntity blockEntity = level.getBlockEntity(ref.pos);
            if (!(blockEntity instanceof Container container) || !isStorage(container) || !seen.add(container)) {
                continue;
            }
            out.add(container);
        }
        return out;
    }

    private static ServerLevel findLevel(ServerPlayer player, String dimensionId) {
        if (!(player.level() instanceof ServerLevel current) || current.getServer() == null) {
            return null;
        }
        for (ServerLevel level : current.getServer().getAllLevels()) {
            if (level.dimension().identifier().toString().equals(dimensionId)) {
                return level;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Persistence (player NBT via ServerPlayerMixin)
    // ------------------------------------------------------------------

    public static void save(ServerPlayer player, ValueOutput output) {
        VftOpenedContainers data = data(player);
        if (data.refs.isEmpty()) {
            return;
        }
        ValueOutput.ValueOutputList list = output.childrenList(NBT_KEY);
        for (VftOpenedContainers.Ref ref : data.refs.values()) {
            ValueOutput child = list.addChild();
            child.putString("Dim", ref.dimension);
            child.putInt("X", ref.pos.getX());
            child.putInt("Y", ref.pos.getY());
            child.putInt("Z", ref.pos.getZ());
        }
    }

    public static void load(ServerPlayer player, ValueInput input) {
        VftOpenedContainers data = data(player);
        data.clear();
        input.childrenListOrEmpty(NBT_KEY).forEach(child -> {
            String dim = child.getStringOr("Dim", "");
            if (dim.isEmpty()) {
                return;
            }
            BlockPos pos = new BlockPos(child.getIntOr("X", 0), child.getIntOr("Y", 0), child.getIntOr("Z", 0));
            data.add(dim, pos);
        });
    }

    public static void copy(ServerPlayer from, ServerPlayer to) {
        data(to).copyFrom(data(from));
    }
}
