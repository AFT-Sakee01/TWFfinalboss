package dev.twf.finalboss.boss;

import dev.twf.finalboss.TwfFinalBoss;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Personal statistics only. Action buttons go through the validated range command. */
record RangeStats(int entity, int generation, int drill, int state, int round, int timer,
                  int players, boolean control, boolean loop, boolean menu,
                  int hits, float damage, float last, float dps, int taken, float loss, int perfect, int targets)
        implements CustomPacketPayload {
    static final Type<RangeStats> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(TwfFinalBoss.ID,"range_stats"));
    @Override public Type<RangeStats> type() { return TYPE; }
    static final int IDLE=0, READY=1, CAST=2, RECOVER=3, DONE=4, DEMO=5, SHOW=6;
    // SHOW reserves timer 0 for barrage, 1..5 for full phases, and 6 for single-drill repeats.
    static final int TARGETS=6;
    boolean single() { return state==SHOW && timer==TARGETS; }
    boolean barrage() { return state==SHOW && timer==0; }
    static final RangeStats OFF=new RangeStats(-1,0,0,0,0,0,0,false,false,false,0,0,0,0,0,0,0,0);
    void write(FriendlyByteBuf b) {
        b.writeVarInt(entity).writeVarInt(generation).writeVarInt(drill).writeVarInt(state)
                .writeVarInt(round).writeVarInt(timer).writeVarInt(players);
        b.writeBoolean(control).writeBoolean(loop).writeBoolean(menu);
        b.writeVarInt(hits).writeFloat(damage).writeFloat(last).writeFloat(dps);
        b.writeVarInt(taken).writeFloat(loss);
        b.writeVarInt(perfect);
        if(state==SHOW) b.writeByte(targets);
    }
    static RangeStats read(FriendlyByteBuf b) {
        int entity=b.readVarInt(), generation=b.readVarInt(), drill=b.readVarInt(), state=b.readVarInt();
        return new RangeStats(entity,generation,drill,state,
                b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readBoolean(),
                b.readBoolean(),b.readVarInt(),b.readFloat(),b.readFloat(),b.readFloat(),
                b.readVarInt(),b.readFloat(),b.readVarInt(),state==SHOW?b.readUnsignedByte():0);
    }
}
