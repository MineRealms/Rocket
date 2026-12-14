package cn.minerealms.ImmersiveAstra.belt.life;

import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import static cn.minerealms.ImmersiveAstra.belt.life.BeltSpecies.*;

/** One cutout atlas, ordinary mob lighting, no framebuffer changes or per-frame geometry. */
final class BeltRenderer extends MobRenderer<BeltActor, BeltRenderer.Rig> {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath("immersiveastra","textures/entity/belt/expedition.png");

    BeltRenderer(EntityRendererProvider.Context context, BeltSpecies kind) {
        super(context, new Rig(kind), kind.crew() ? .25f : .12f);
    }

    @Override public ResourceLocation getTextureLocation(BeltActor entity) { return TEXTURE; }

    private static final int ALLOY=0, CHALK=1, CARBON=2, JOINT=3, ORANGE=4, GOLD=5, GLASS=6, LIGHT=7,
            RUST=8, SAND=9, TEAL=10, CYAN=11, ICE=12, INDIGO=13, AMETHYST=14, PLASMA=15;

    private static CubeListBuilder part(int material) {
        return CubeListBuilder.create().texOffs(material%4*64, material/4*32);
    }

    private static CubeListBuilder patch(CubeListBuilder shape, int material) {
        return shape.texOffs(material%4*64, material/4*32);
    }

    private static PartDefinition node(PartDefinition owner, String id, float x, float y, float z, CubeListBuilder mesh) {
        return owner.addOrReplaceChild(id, mesh, PartPose.offset(x,y,z));
    }

    static final class Rig extends HierarchicalModel<BeltActor> {
        private final ModelPart root, base, head, signal, crate;
        private final ModelPart[] limbs;
        private final BeltSpecies kind;
        private final float centerY;

        Rig(BeltSpecies kind) {
            this.kind = kind;
            MeshDefinition mesh = new MeshDefinition();
            centerY = switch (kind) {
                case RAY -> 19;
                case MITE -> 20;
                case DRONE -> 16;
                case WISP -> 12;
                default -> 13;
            };
            var frame = node(mesh.getRoot(), "base", 0, centerY, 0, CubeListBuilder.create());
            switch (kind) {
                case RAY -> ray(frame);
                case MITE -> mite(frame);
                case DRONE -> drone(frame);
                case WISP -> wisp(frame);
                default -> crew(frame,kind);
            }
            root = LayerDefinition.create(mesh, 256, 128).bakeRoot();
            base = root.getChild("base");
            head = base.getChild("head");
            signal = head.getChild("signal");
            crate = kind == PORTER ? base.getChild("crate") : null;
            limbs = new ModelPart[kind == MITE ? 8 : kind == WISP ? 6 : 4];
            for (int i = 0; i < limbs.length; i++) limbs[i] = base.getChild("limb" + i);
        }

        private static void ray(PartDefinition base) {
            var shell = part(TEAL).addBox(-4,-2,-6,8,4,12);
            patch(shell,ICE).addBox(-3,1.4f,-6,6,1,10);
            patch(shell,INDIGO).addBox(-2,-2.6f,-4,4,1,11);
            node(base,"body",0,0,0,shell);
            var head = node(base,"head",0,0,-5,part(TEAL).addBox(-4,-1.8f,-3,8,3,4));
            node(head,"signal",0,0,-3,part(CYAN).addBox(-3,-1,-.4f,6,1,1));
            for (int side : new int[]{-1,1}) {
                var wing = part(TEAL).addBox(side < 0 ? -6 : 0,-.9f,-5,6,2,11);
                patch(wing,ICE).addBox(side < 0 ? -7 : 5,-.6f,-3,2,1,10);
                patch(wing,INDIGO).addBox(side < 0 ? -10 : 6,-.5f,-1,4,1,7);
                patch(wing,CYAN).addBox(side < 0 ? -12 : 10,-.5f,2,2,1,5);
                patch(wing,CYAN).addBox(side < 0 ? -4 : 1,-1.1f,-4,3,1,1);
                node(base,"limb"+(side < 0 ? 0 : 1),side*3,0,0,wing);
                node(head,"fin"+side,side*3,0,-2,part(ICE).addBox(-.5f,-1,-4,1,2,4));
            }
            node(base,"limb2",0,0,6,part(TEAL).addBox(-1,-1,0,2,2,8));
            var tip = part(INDIGO).addBox(-.5f,-.5f,0,1,1,6);
            patch(tip,CYAN).addBox(-1,-1,5,2,2,2);
            node(base,"limb3",0,0,14,tip);
        }

        private static void mite(PartDefinition base) {
            var shell = part(CARBON).addBox(-3,-2,-4,6,4,9);
            for (int z = -2; z <= 4; z += 3) patch(shell,RUST).addBox(-3.5f,-3,z,7,3,2);
            node(base,"shell",0,0,0,shell);
            var head = node(base,"head",0,0,-4,part(JOINT).addBox(-2.5f,-2,-3,5,4,4));
            node(head,"signal",0,-1,-3,part(ORANGE).addBox(-2,-.5f,-.4f,4,1,1));
            for (int i=0; i<8; i++) {
                int s = i%2==0 ? -1 : 1;
                var leg = part(RUST).addBox(s<0 ? -3 : 0,-1,-.6f,3,1,1);
                patch(leg,CARBON).addBox(s<0 ? -3 : 2,-1,-.5f,1,4,1);
                patch(leg,SAND).addBox(s<0 ? -4 : 2,3,-.5f,2,1,1);
                node(base,"limb"+i,s*2,0,-3+2*(i/2),leg);
                if (i < 2) node(head,"jaw"+i,s*1.8f,1,-3,part(SAND).addBox(-.5f,-.5f,-2,1,1,3));
            }
        }

        private static void drone(PartDefinition base) {
            var body = part(ALLOY).addBox(-5,-4,-4,10,8,8);
            patch(body,CHALK).addBox(-5.5f,-4.5f,-4.5f,11,2,9);
            patch(body,CARBON).addBox(-4,3,-3,8,2,6);
            patch(body,ORANGE).addBox(-5,-4.7f,-3,10,1,2);
            patch(body,JOINT).addBox(-4,-3,4,8,6,2);
            patch(body,LIGHT).addBox(-3,-1,5.5f,6,1,1);
            node(base, "core",0,0,0,body);
            var head = node(base,"head",0,0,-4,part(CARBON).addBox(-3,-2,-2,6,4,3));
            node(head,"lens",0,0,-2,part(GLASS).addBox(-2,-1.5f,-1,4,3,1));
            node(head,"signal",0,0,-3,part(ORANGE).addBox(-1,-1,-.5f,2,2,1));
            for (int i=0; i<4; i++) {
                int s = i%2==0 ? -1 : 1;
                var piece = part(JOINT).addBox(-1,-1,-1,2,2,3);
                if (i<2) {
                    patch(piece,CHALK).addBox(-1.5f,-2,-3,3,5,6);
                    patch(piece,ORANGE).addBox(-1.6f,-1,-3.1f,3,1,6);
                    patch(piece,JOINT).addBox(-1,3,-1,2,2,3);
                    patch(piece,LIGHT).addBox(-1,4.5f,-1,2,1,3);
                } else {
                    patch(piece,ALLOY).addBox(-.5f,0,-1,1,4,1);
                    patch(piece,GOLD).addBox(-1,3,-3,2,1,3);
                }
                node(base,"limb"+i,i<2 ? 6*s : 3*s,i<2 ? -1 : 3,i<2 ? 0 : -2,piece);
            }
        }

        private static void wisp(PartDefinition base) {
            var bell = part(INDIGO).addBox(-5,-4,-5,10,6,10);
            patch(bell,AMETHYST).addBox(-4,-5,-4,8,2,8);
            patch(bell,PLASMA).addBox(-2,-5.5f,-2,4,1,4);
            patch(bell,AMETHYST).addBox(-6,1,-6,12,2,12);
            var head = node(base,"head",0,0,0,bell);
            node(head,"signal",0,0,-5,part(PLASMA).addBox(-3,-2,-.5f,6,2,1));
            for (int i=0; i<6; i++) {
                double a = i * Math.PI/3;
                var strand = part(INDIGO).addBox(-1,0,-1,2,4,2);
                patch(strand,AMETHYST).addBox(-.5f,4,-.5f,1,4,1);
                patch(strand,PLASMA).addBox(-.5f,8,-.5f,1,1,1);
                node(base,"limb"+i,(float)Math.cos(a)*4,3,(float)Math.sin(a)*4,strand);
            }
        }

        private static void crew(PartDefinition base, BeltSpecies kind) {
            int trim = kind == PILOT ? CYAN : kind == PORTER ? GOLD : ORANGE;
            var shell = part(CARBON).addBox(-4,-10,-2.5f,8,10,5);
            patch(shell,ALLOY).addBox(-4,-9,-3,8,5,2);
            patch(shell,trim).addBox(-4,-7,-3.5f,8,1,1);
            patch(shell,JOINT).addBox(-4,-2,-3,8,2,6);
            patch(shell,ALLOY).addBox(-3,-10,2.5f,6,9,3);
            patch(shell,LIGHT).addBox(-2,-8,5,4,1,1);
            if (kind == PORTER) {
                var box = part(SAND).addBox(-4,-9,5.5f,8,8,5);
                patch(box,JOINT).addBox(-4,-6,5.7f,8,1,5);
                patch(box,GOLD).addBox(-1,-7,10,2,3,1);
                node(base, "crate",0,0,0,box);
            }
            node(base,"chest",0,0,0,shell);
            var helmet = part(kind==BOARDER ? RUST : CHALK).addBox(-4,-8,-4,8,8,8);
            patch(helmet,JOINT).addBox(-4,-6,-4.5f,8,5,2);
            patch(helmet,GLASS).addBox(-3.5f,-5.5f,-5,7,4,1);
            patch(helmet,trim).addBox(-4,-8,-.5f,8,1,2);
            var head = node(base,"head",0,-10,0,helmet);
            node(head,"signal",0,-3,-5,part(trim).addBox(-3,-1,-.3f,6,1,1));
            for (int i=0; i<4; i++) {
                boolean arm = i < 2;
                int s = i%2==0 ? -1 : 1;
                var limb = part(CARBON).addBox(-1.5f,0,-2,3,9,4);
                patch(limb,arm ? trim : ALLOY).addBox(-2,0,-2,4,3,4);
                patch(limb,JOINT).addBox(-1.5f,7,-2.4f,3,arm ? 3 : 4,5);
                node(base,"limb"+i,(arm ? 5 : 2)*s,arm ? -9 : 0,0,limb);
            }
        }

        @Override public ModelPart root() { return root; }

        @Override public void setupAnim(BeltActor actor, float swing, float amplitude, float age, float yaw, float pitch) {
            int pose = actor.posture();
            boolean primed = pose == BeltActor.WINDUP;
            if (crate != null) crate.visible = pose == BeltActor.HAUL;
            float wave = Mth.sin(age * (kind == MITE ? .64f : .15f));
            float pulse = primed ? 1.7f + Mth.sin(age*.7f)*.26f : 1;
            signal.xScale = signal.yScale = pulse;
            signal.visible = pose != BeltActor.SAFE || age % 60 < 12;
            base.y = centerY + (kind == MITE ? 0 : wave*.55f);
            head.xRot = pitch * Mth.DEG_TO_RAD * .45f;
            head.yRot = yaw * Mth.DEG_TO_RAD * .6f;
            if (kind == RAY) {
                float a = age * (pose == BeltActor.TRACK ? .3f : .12f);
                limbs[0].zRot = .1f + .52f*Mth.sin(a);
                limbs[1].zRot = -limbs[0].zRot;
                limbs[2].yRot = Mth.sin(a-.5f)*.16f;
                limbs[3].x = limbs[2].yRot*8;
                limbs[3].yRot = Mth.sin(a-1)*.28f;
                base.xRot = pitch * Mth.DEG_TO_RAD * .55f;
            } else if (kind == MITE) {
                for (int i=0; i<8; i++) {
                    float s = (i%2==0 ? -1 : 1);
                    limbs[i].yRot = s * (.35f - (i/2)*.24f + Mth.cos(age*.54f+i)*.24f);
                    limbs[i].zRot = s * (primed ? .75f : pose == BeltActor.LUNGE ? -.72f : wave*.18f);
                }
            } else if (kind == DRONE) {
                limbs[0].zRot = .06f + wave*.12f;
                limbs[1].zRot = -limbs[0].zRot;
                limbs[2].xRot = limbs[3].xRot = primed ? -1.35f : -.38f + wave*.18f;
                head.yRot += pose == BeltActor.REST ? wave*.5f : 0;
            } else if (kind == WISP) {
                float squeeze = primed ? .72f : 1+wave*.075f;
                head.xScale = head.zScale = squeeze;
                head.yScale = 2-squeeze;
                for (int i=0;i<6;i++) {
                    limbs[i].zRot = Mth.cos(i*1.047f) * (.32f + wave*.24f);
                    limbs[i].xRot = Mth.sin(i*1.047f) * (.32f + wave*.24f);
                }
            } else {
                for (int i=0;i<4;i++) {
                    int sign = (i%2 == 0 ? 1 : -1);
                    limbs[i].xRot = i<2 ? (primed ? -1.35f : -.33f) + wave*.15f*sign : .23f + wave*.26f*sign;
                    limbs[i].zRot = (i<2 ? .19f : .05f)*sign;
                }
            }
        }
    }
}
