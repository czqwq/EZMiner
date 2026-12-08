package com.czqwq.EZMiner.network;

import com.czqwq.EZMiner.ClientProxy;
import com.czqwq.EZMiner.EZMiner;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** Server → Client: confirms whether the requested tool swap was applied. */
public class PacketToolSwapResult implements IMessage {

    private int requestId;
    private boolean applied;

    public PacketToolSwapResult() {}

    public PacketToolSwapResult(int requestId, boolean applied) {
        this.requestId = requestId;
        this.applied = applied;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        // The leading two bytes were the hotbar slot and the toolbox's internal slot.
        buf.skipBytes(2);
        if (buf.isReadable()) {
            requestId = buf.readInt();
            applied = buf.readBoolean();
        }
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeByte(-1);
        buf.writeByte(-1);
        buf.writeInt(requestId);
        buf.writeBoolean(applied);
    }

    public static class Handler implements IMessageHandler<PacketToolSwapResult, IMessage> {

        @Override
        public IMessage onMessage(PacketToolSwapResult msg, MessageContext ctx) {
            if (msg.requestId != 0 && EZMiner.proxy instanceof ClientProxy proxy) {
                proxy.onClientThread(ctx, () -> proxy.smartToolSwitchHandler.onSwapResult(msg.requestId, msg.applied));
            }
            return null;
        }
    }
}
