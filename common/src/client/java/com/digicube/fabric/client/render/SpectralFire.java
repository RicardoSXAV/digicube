package com.digicube.fabric.client.render;

import com.digicube.Constants;
import com.digicube.entity.AttackGeometry;
import com.digicube.entity.FledglingContacts;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;

final class SpectralFire {
    private static final RenderType PAINT=RenderTypes.breezeWind(Constants.id("textures/effect/spectral.png"),0,0);

    static void submit(DigimonRenderState state, PoseStack stack, SubmitNodeCollector collector, CameraRenderState camera) {
        var frame=state.fledgling;
        if (state.isInvisible || frame==null) return;
        double clock=state.fledglingTime, age=clock-frame.start();
        if (age>34 && frame.impacts().isEmpty() && frame.shot()==null) return;
        Vec3 origin=new Vec3(state.x,state.y,state.z);
        Vec3 mouth=frame.clip().equals("spiral_twister") && age<23 && (frame.stop()<0 || age<frame.stop())
                ? AttackGeometry.world(origin,FledglingContacts.local(frame.clip(),age),state.bodyRot) : null;
        collector.submitCustomGeometry(stack,PAINT,(pose,out) -> {
            var ribbons=new SpectralRibbons(camera.pos,(a,b,wa,wb,row,u,v,alpha) -> {
                if (alpha<.018) return;
                int color=((int)(255*Math.min(alpha,1))<<24) | 0xffffff;
                double start=.5+63*u, end=.5+63*v, top=row*16+.5, bottom=top+15;
                if (row>=8) {
                    start=end=32.5;
                    top=bottom=row==8 ? 71.5 : 118.5;
                }
                vertex(pose,out,a.subtract(wa).subtract(origin),color,start,top);
                vertex(pose,out,b.subtract(wb).subtract(origin),color,end,top);
                vertex(pose,out,b.add(wb).subtract(origin),color,end,bottom);
                vertex(pose,out,a.add(wa).subtract(origin),color,start,bottom);
            });
            ribbons.draw(frame,clock,mouth);
        });
    }

    private static void vertex(PoseStack.Pose pose,VertexConsumer out,Vec3 p,int tint,double u,double v) {
        out.addVertex(pose,(float)p.x,(float)p.y,(float)p.z).setColor(tint)
                .setUv((float)(u/64),(float)(v/128)).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose,0,1,0);
    }
}
