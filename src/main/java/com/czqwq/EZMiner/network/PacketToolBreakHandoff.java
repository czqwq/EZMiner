package com.czqwq.EZMiner.network;

import com.czqwq.EZMiner.ClientProxy;
import com.czqwq.EZMiner.EZMiner;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** Server → Client: ask whether smart switching may select a replacement for the pending chain block. */
public class PacketToolBreakHandoff implements IMessage {

    private long handoffId;
    private int dimension;

    public PacketToolBreakHandoff() {}

    public PacketToolBreakHandoff(long handoffId, int dimension) {
        this.handoffId = handoffId;
        this.dimension = dimension;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        if (buf.isReadable()) {
            handoffId = buf.readLong();
            dimension = buf.readInt();
        }
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeLong(handoffId);
        buf.writeInt(dimension);
    }

    public static class Handler implements IMessageHandler<PacketToolBreakHandoff, IMessage> {

        @Override
        public IMessage onMessage(PacketToolBreakHandoff msg, MessageContext ctx) {
            if (msg.handoffId != 0 && EZMiner.proxy instanceof ClientProxy proxy) {
                proxy.onClientThread(
                    ctx,
                    () -> proxy.smartToolSwitchHandler.onToolBreakHandoff(msg.handoffId, msg.dimension));
            }
            return null;
        }
    }
}
