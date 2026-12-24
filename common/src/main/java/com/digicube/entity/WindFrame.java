package com.digicube.entity;

import com.digicube.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Only present during a cast. World points use signed offsets from one double precision origin (1/512 block). */
public record WindFrame(int entity, Vec3 origin, WindPose pose, float pitch, float bank, int recovery,
                        List<Vec3> spine, WindPath path, double distance, List<Needle> needles) implements CustomPacketPayload {
    public record Needle(Vec3 from, Vec3 to, int impact, int age, int bank) {}
    public static final Type<WindFrame> TYPE = new Type<>(Constants.id("wind_frame"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WindFrame> CODEC = StreamCodec.of(
            (buf, frame) -> frame.write(buf), WindFrame::read);
    @Override public Type<WindFrame> type() { return TYPE; }

    /** A lost or empty packet ends combat immediately. Only the local pose can coast to rest. */
    static WindFrame display(WindFrame prior, WindFrame frame) {
        if (frame!=null && frame.spine.isEmpty()) frame = null;
        if (prior==null) return frame;
        WindPose next = frame==null ? WindPose.NONE : frame.pose;
        WindPose blended = next.following(prior.pose);
        if (blended==next) return frame;
        if (frame==null) return new WindFrame(prior.entity,prior.origin,blended,prior.pitch,prior.bank,0,
                prior.spine,new WindPath(List.of()),-1,List.of());
        return new WindFrame(frame.entity,frame.origin,blended,frame.pitch,frame.bank,frame.recovery,
                frame.spine,frame.path,frame.distance,frame.needles);
    }

    private void put(RegistryFriendlyByteBuf b, Vec3 v) {
        Vec3 d = v.subtract(origin);
        for (double x : new double[]{d.x, d.y, d.z}) b.writeShort((int)Math.clamp(Math.round(x*512), -32768L, 32767L));
    }
    private static Vec3 get(RegistryFriendlyByteBuf b, Vec3 base) {
        return base.add(b.readShort()/512., b.readShort()/512., b.readShort()/512.);
    }

    private void write(RegistryFriendlyByteBuf b) {
        b.writeVarInt(entity);
        b.writeDouble(origin.x);
        b.writeDouble(origin.y);
        b.writeDouble(origin.z);
        b.writeByte((int)pose.needle());
        b.writeBoolean(pose.low());
        b.writeByte((int)pose.draw());
        b.writeByte((int)pose.release());
        b.writeBoolean(pose.quick());
        b.writeByte(pose.turn());
        b.writeFloat(pitch);
        b.writeFloat(bank);
        b.writeByte(recovery);
        for (var points : List.of(spine, path.knots())) {
            b.writeByte(points.size());
            for (Vec3 p : points) put(b,p);
        }
        b.writeFloat((float)distance);
        b.writeByte(needles.size());
        for (var n : needles) {
            put(b,n.from);
            put(b,n.to);
            b.writeByte(n.impact);
            b.writeByte(n.age);
            b.writeByte(n.bank);
        }
    }

    private static List<Vec3> points(RegistryFriendlyByteBuf b, Vec3 base) {
        int count = b.readUnsignedByte();
        var result = new ArrayList<Vec3>(count);
        for (int i=0; i<count; i++) result.add(get(b,base));
        return List.copyOf(result);
    }

    private static WindFrame read(RegistryFriendlyByteBuf b) {
        int id = b.readVarInt();
        var base = new Vec3(b.readDouble(),b.readDouble(),b.readDouble());
        WindPose pose = new WindPose(b.readByte(),b.readBoolean(),b.readByte(),b.readByte(),b.readBoolean(),b.readByte());
        float pitch = b.readFloat(), bank = b.readFloat();
        int recovery = b.readUnsignedByte();
        var spine = points(b,base);
        var path = new WindPath(points(b,base));
        double distance = b.readFloat();
        int count = b.readUnsignedByte();
        var shots = new ArrayList<Needle>(count);
        for (int i=0; i<count; i++) shots.add(new Needle(get(b,base),get(b,base),b.readByte(),b.readByte(),b.readByte()));
        return new WindFrame(id,base,pose,pitch,bank,recovery,spine,path,distance,List.copyOf(shots));
    }
}
