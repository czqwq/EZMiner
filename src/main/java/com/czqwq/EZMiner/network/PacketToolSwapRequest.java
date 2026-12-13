package com.czqwq.EZMiner.network;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.S09PacketHeldItemChange;

import com.czqwq.EZMiner.EZMiner;
import com.czqwq.EZMiner.compat.GT5ToolCompat;
import com.czqwq.EZMiner.core.Manager;
import com.czqwq.EZMiner.core.PlayerManager;
import com.czqwq.EZMiner.toolswap.ToolSwapTarget;
import com.czqwq.EZMiner.toolswap.server.MinecraftToolSwapInventoryPort;
import com.czqwq.EZMiner.toolswap.server.ToolSwapServerService;
import com.czqwq.EZMiner.utils.ToolHarvestEligibility;
import com.github.bsideup.jabel.Desugar;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** Client → Server: select a tool for a nearby block or authorize a pending chain handoff. */
public class PacketToolSwapRequest implements IMessage {

    private int targetX;
    private int targetY;
    private int targetZ;
    private int candidateSlot;
    private boolean extended;
    private int dimension;
    private int anchorSlot;
    private int requestId;
    private long handoffId;
    private boolean allowFullInventory;

    public PacketToolSwapRequest() {}

    public PacketToolSwapRequest(int x, int y, int z, int candidateSlot, int dimension, int anchorSlot, int requestId) {
        targetX = x;
        targetY = y;
        targetZ = z;
        this.candidateSlot = candidateSlot;
        extended = true;
        this.dimension = dimension;
        this.anchorSlot = anchorSlot;
        this.requestId = requestId;
    }

    public static PacketToolSwapRequest acceptHandoff(long handoffId, int dimension, boolean allowFullInventory) {
        PacketToolSwapRequest request = new PacketToolSwapRequest(0, 0, 0, -1, dimension, -1, 0);
        request.handoffId = handoffId;
        request.allowFullInventory = allowFullInventory;
        return request;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        targetX = buf.readInt();
        targetY = buf.readInt();
        targetZ = buf.readInt();
        candidateSlot = buf.readByte();
        extended = buf.isReadable();
        if (extended) {
            dimension = buf.readInt();
            anchorSlot = buf.readByte();
            requestId = buf.readInt();
            handoffId = buf.readLong();
            allowFullInventory = buf.readBoolean();
        }
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(targetX);
        buf.writeInt(targetY);
        buf.writeInt(targetZ);
        buf.writeByte(candidateSlot);
        if (extended) {
            buf.writeInt(dimension);
            buf.writeByte(anchorSlot);
            buf.writeInt(requestId);
            buf.writeLong(handoffId);
            buf.writeBoolean(allowFullInventory);
        }
    }

    public static class Handler implements IMessageHandler<PacketToolSwapRequest, IMessage> {

        @Override
        public IMessage onMessage(PacketToolSwapRequest msg, MessageContext ctx) {
            return MainThreadEnforcer.deferInventoryOperation(ctx, player -> {
                boolean applied = apply(msg, player);
                if (msg.requestId != 0) {
                    EZMiner.network.network.sendTo(new PacketToolSwapResult(msg.requestId, applied), player);
                }
            });
        }

        private static boolean apply(PacketToolSwapRequest msg, EntityPlayerMP player) {
            MinecraftToolSwapInventoryPort inventory = new MinecraftToolSwapInventoryPort(player);
            if (!inventory.isPlayerAlive() || !inventory.hasPersonalInventoryWindow0()
                || !inventory.isCursorEmpty()
                || player.isUsingItem()
                || (msg.extended && msg.dimension != player.dimension)) return false;

            int anchor = inventory.selectedHotbarSlot();
            if (anchor < 0 || anchor >= InventoryPlayer.getHotbarSize()) return false;
            PlayerManager playerManager = PlayerManager.instance;
            Manager manager = playerManager == null ? null : playerManager.managers.get(player.getUniqueID());
            if (manager == null || manager.player != player) return false;
            if (msg.handoffId != 0) return applyHandoff(msg, player, inventory, anchor, manager);
            if (manager.isInOperate()) return false;
            if (msg.extended && msg.anchorSlot != anchor) return false;
            int slot = msg.candidateSlot;
            if (slot < 0 || slot >= player.inventory.mainInventory.length) return false;
            double reach = player.theItemInWorldManager.getBlockReachDistance() + 1.0D;
            if (player.getDistanceSq(msg.targetX + 0.5D, msg.targetY - 1.0D, msg.targetZ + 0.5D) > reach * reach) {
                return false;
            }
            ToolSwapTarget target = ToolSwapTarget.find(player.worldObj, msg.targetX, msg.targetY, msg.targetZ);
            if (target == null) return false;
            return select(player, inventory, anchor, candidate(player, inventory, target, slot));
        }

        private static boolean applyHandoff(PacketToolSwapRequest msg, EntityPlayerMP player,
            MinecraftToolSwapInventoryPort inventory, int anchor, Manager manager) {
            if (manager.operator == null) return false;
            ToolSwapTarget target = manager.operator.getToolHandoffTarget(msg.handoffId);
            if (target == null) return false;

            // A held toolbox can switch to a different internal tool without moving any inventory slots.
            if (GT5ToolCompat.isGTToolbox(inventory.readInventorySlot(anchor))
                && select(player, inventory, anchor, candidate(player, inventory, target, anchor))) return true;

            int hotbarSize = InventoryPlayer.getHotbarSize();
            ToolCandidate best = bestCandidate(player, inventory, target, anchor, 0, hotbarSize);
            if (best == null && msg.allowFullInventory && ToolSwapServerService.canBorrow(player)) {
                best = bestCandidate(
                    player,
                    inventory,
                    target,
                    anchor,
                    hotbarSize,
                    player.inventory.mainInventory.length);
            }
            return select(player, inventory, anchor, best);
        }

        private static ToolCandidate bestCandidate(EntityPlayerMP player, MinecraftToolSwapInventoryPort inventory,
            ToolSwapTarget target, int anchor, int from, int to) {
            ToolCandidate best = null;
            for (int slot = from; slot < to; slot++) {
                if (slot == anchor) continue;
                ToolCandidate candidate = candidate(player, inventory, target, slot);
                if (candidate != null && (best == null || candidate.durability() > best.durability())) best = candidate;
            }
            return best;
        }

        private static ToolCandidate candidate(EntityPlayerMP player, MinecraftToolSwapInventoryPort inventory,
            ToolSwapTarget target, int slot) {
            ItemStack stack = inventory.readInventorySlot(slot);
            if (GT5ToolCompat.isGTToolbox(stack)) {
                int internal = GT5ToolCompat.findBestToolboxSlotForBlock(
                    stack,
                    target.block(),
                    target.meta(),
                    tool -> player.capabilities.isCreativeMode || target.canSurvive(tool, player.worldObj));
                // Prefer a direct tool when there is one in the same set of slots.
                return internal < 0 ? null : new ToolCandidate(slot, internal, 0);
            }
            if (!ToolHarvestEligibility.isEligible(stack, target.block(), target.meta())
                || (!player.capabilities.isCreativeMode && !target.canSurvive(stack, player.worldObj))) return null;
            return new ToolCandidate(slot, -1, ToolHarvestEligibility.remainingDurability(stack));
        }

        private static boolean select(EntityPlayerMP player, MinecraftToolSwapInventoryPort inventory, int anchor,
            ToolCandidate candidate) {
            if (candidate == null) return false;
            int slot = candidate.slot();
            boolean borrow = slot >= InventoryPlayer.getHotbarSize();
            if (borrow && !ToolSwapServerService.canBorrow(player)) return false;
            boolean toolbox = candidate.internalSlot() >= 0;
            if (toolbox
                && !GT5ToolCompat.selectToolboxTool(inventory.readInventorySlot(slot), candidate.internalSlot())) {
                return false;
            }

            if (borrow) {
                ToolSwapServerService.borrow(player, inventory, anchor, slot);
            } else if (anchor != slot) {
                player.inventory.currentItem = slot;
                player.playerNetServerHandler.sendPacket(new S09PacketHeldItemChange(slot));
            }
            if (borrow || toolbox) inventory.syncInventoryDifference();
            return true;
        }

        @Desugar
        private record ToolCandidate(int slot, int internalSlot, long durability) {}
    }
}
