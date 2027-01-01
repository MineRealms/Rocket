package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.frontier.banking.InterstellarBanker;
import cn.minerealms.ImmersiveAstra.storage.NpcActing;
import cn.minerealms.ImmersiveAstra.storage.NpcGaze;
import static cn.minerealms.ImmersiveAstra.storage.NpcNuance.ease;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;

/** Head-local pixels in the model's own texture pass. The model owns one scratch
 *  pose, overwritten on every setupAnim, including distant and sleeping actors. */
public final class AlienFace {
    private static final ResourceLocation LAYOUT = ResourceLocation.fromNamespaceAndPath(
            IA.MODID, "textures/entity/resident_faces.v1");

    /** Sample the original lit window and its surround. Coordinates are texel
     *  centres in the shipping atlas, also chosen to survive 16x decimation. */
    public enum Style {
        LUNAR(28, 23, 27, 34),
        CANOPY(13, 11, 11, 11, 128, 64),
        ANT(9, 11, 11, 11, 128, 64),
        FUNGUS(9, 11, 11, 11, 128, 64),
        MEDUSAN(13, 14, 13, 14),
        MARS(31, 21, 29, 32),
        WARDEN(41, 25, 35, 34),
        EVA(30, 20, 30, 26),
        PILOT(22, 20, 18, 24),
        EXCHANGE(30, 20, 30, 22),
        BROKER(15, 10, 13, 13, 64, 64),
        SITE(27, 18, 25, 26),
        VENT(27, 18, 25, 26),
        MENDER(26, 18, 28, 20),
        SENTRY(27, 19, 36, 20),
        MERCURY(21, 51, 26, 52, 64, 64),
        VENUS(85, 6, 86, 8),
        PATROL(136, 66, 143, 79, 256, 256),
        GATHERER(136, 66, 143, 79, 256, 256),
        PRIEST(136, 66, 143, 79, 256, 256),
        ECHO(136, 66, 143, 79, 256, 256),
        PRELATE(136, 66, 143, 79, 256, 256);

        final float u, v, baseU, baseV;
        Style(int x, int y, int bx, int by) {
            this(x, y, bx, by, 128, 128);
        }

        Style(int x, int y, int bx, int by, int width, int height) {
            u = (x + .5f) / width;
            v = (y + .5f) / height;
            baseU = (bx + .5f) / width;
            baseV = (by + .5f) / height;
        }
    }

    public abstract static class Model<T extends Mob> extends HierarchicalModel<T> {
        protected final AlienFace acting = new AlienFace();

        protected Model() {}
        protected Model(Function<ResourceLocation, RenderType> type) { super(type); }

        public final void expressions(Style style, ResourceLocation skin) {
            acting.bind(style, skin);
        }

        protected void resetPosture(ModelPart body, ModelPart right, ModelPart left) {
            if (body != null) body.resetPose();
            if (right != null) right.resetPose();
            if (left != null) left.resetPose();
        }

        @Override public void renderToBuffer(PoseStack stack, VertexConsumer out, int light, int overlay, float r, float g, float b, float a) {
            super.renderToBuffer(stack, out, light, overlay, r, g, b, a);
            acting.draw(stack, out, light, overlay, r, g, b, a);
        }
    }

    private Style style;
    private boolean compatible, machine;
    private ModelPart head;
    private NpcActing.Frame frame;
    private float wide, pinch, worry, wrath, joy, soft, droop, closed, speaking, dx, dy;
    private float skew, alert, bashful;

    // Entity renderers are rebuilt on resource reload. Unknown skins retain
    // their own face and still receive all skeletal gestures.
    public void bind(Style style, ResourceLocation skin) {
        this.style = style;
        compatible = supports(skin);
        machine = style==Style.WARDEN || style==Style.MERCURY || style==Style.MENDER || style==Style.SENTRY;
    }

    public static boolean supports(ResourceLocation skin) {
        // RedvaultRenderer never binds the banker. Keep that exclusion even
        // if a replacement pack supplies a general resident layout marker.
        if (skin.getPath().equals("textures/entity/interstellar_banker.png")) return false;
        var resources = Minecraft.getInstance().getResourceManager();
        // Forge can group mod packs for getResource but exposes individual
        // sources in both stacks. Only the highest priority skin is visible.
        var skins = resources.getResourceStack(skin);
        if (skins.isEmpty()) return false;
        String source = skins.get(skins.size() - 1).sourcePackId();
        return resources.getResourceStack(LAYOUT).stream()
                .anyMatch(marker -> marker.sourcePackId().equals(source));
    }

    public static boolean busy(Mob mob) {
        return ResidentWeaponLayer.weaponsDrawn(mob) || mob.isPassenger() || mob.isSwimming()
                || !mob.getMainHandItem().isEmpty() || !mob.getOffhandItem().isEmpty();
    }

    public void apply(Mob mob, float age, ModelPart head, ModelPart body,
                      ModelPart right, ModelPart left, boolean busy) {
        // Also enforce the exclusion by entity. A reused model or a custom
        // skin with another path must never put an overlay on the banker.
        this.head = mob instanceof InterstellarBanker ? null : head;
        // These rigs assign yaw and pitch in setupAnim. Roll belongs to this
        // pass and must not leak into another resident, even beyond the LOD.
        head.zRot = 0;
        frame = NpcActing.sample(mob, age, machine);
        wide = pinch = worry = wrath = joy = soft = droop = closed = speaking = dx = dy = 0;
        skew = alert = bashful = 0;
        if (frame.detail() == 0) return;
        // Rigid housings can pitch and follow a signal, but do not mime a
        // human hand rubbing the face or raising a waving arm.
        NpcActing.animate(frame, mob, head, body, machine ? null : right, machine ? null : left, busy);
        if (style == null || this.head == null) return;
        if (mob.isSleeping() || mob.isDeadOrDying()) {
            closed = droop = 1;
            return;
        }
        float previous = frame.carry() * frame.expression();
        if (previous > 0) respond(frame.previous(), previous);
        respond(frame.pose().mood(), frame.expression() - previous);
        skew += .34f * frame.ponder() - .28f * frame.scan();
        wide = Math.min(1, wide + .24f * frame.startle());
        joy = Math.min(1, joy + .18f * frame.laugh());
        // Keep the native face and appendage controls. A second cue can soften a
        // warning or leave a lowered brow above a grateful smile.
        float grief = frame.grief() * (1 - frame.tension());
        float weariness = frame.fatigue() * (1 - .84f * frame.tension());
        worry = Math.max(worry, Math.max(grief * .83f, frame.care() * .60f));
        worry = Math.max(worry, frame.tension() * .42f);
        droop = Math.max(droop, Math.max(grief * .59f, weariness * .66f));
        soft = Math.max(soft, frame.care() * .75f + frame.shy() * .2f);
        joy = Math.max(joy, frame.warmth() * .47f + frame.shy() * .12f);
        joy *= 1 - Math.max(grief * .47f,frame.care() * .75f);
        if (frame.tension() > 0) wide = Math.max(0, wide + frame.breath() * .12f);
        if (frame.focus() > 0) {
            wide = Math.max(wide, frame.focus() * .42f);
            worry = Math.max(worry, frame.focus() * .35f);
        }
        closed = frame.blink();
        boolean talking = frame.pose().inConversation() || frame.pose().speaking();
        speaking = talking ? frame.speech() : Math.max(frame.yawn(), .56f * frame.sigh());
        dx = frame.gazeX();
        dy = frame.gazeY();
        var n = frame.nuance();
        var gaze = frame.attention();
        var motion = gaze.motion();
        // Blend on the native landmarks before the particular rig turns them
        // into eyelids, mandibles, fins, antennae, or a scanner aperture.
        skew = Mth.clamp(skew + .66f*n.asymmetry() - .57f*gaze.arch() + .57f*motion.roll(),-1.28f,1.28f);
        pinch = Mth.clamp(pinch*(1-.56f*frame.amount("HURT")) + .57f*n.wince(),0,1);
        wide = Mth.clamp(wide + .42f*n.fear() - .58f*n.resolve(),0,1);
        worry = Math.max(worry,.77f*n.fear() + .22f*n.wince());
        wrath = Math.max(0,wrath - .53f*n.fear());
        joy = Math.min(1,joy + .31f*n.gratitude() + .29f*n.release());
        droop *= 1-.54f*n.gratitude();
        wide = Mth.clamp(wide + .26f*gaze.brow(),0,1);
        soft = Math.max(soft,.42f*gaze.warmth());
        pinch = Mth.clamp(pinch + .18f*gaze.tension() - .13f*gaze.lift(),0,1);
        if (!machine && !talking) speaking = Math.max(speaking,.6f*gaze.jaw());
        var response = gaze.response();
        var composure = gaze.regulation();
        var reaction = gaze.reaction();
        var feeling = gaze.feeling();
        if (frame.pose().checkingPatients()) {
            // A focus motor changes aperture on the injured area. Organic
            // residents keep the encouraging cheek through the same check.
            float inspect=gaze.convergence();
            if (machine) {
                pinch=Mth.clamp(pinch+.46f*inspect-.23f*composure.settle(),0,1);
                alert=Math.max(alert,inspect);
            } else {
                soft=Math.max(soft,.57f*inspect+.34f*feeling.smile());
                skew=Mth.clamp(skew+.28f*gaze.curl()-.16f*frame.bearing(),-1.28f,1.28f);
            }
        } else if (frame.pose().guarded()) {
            // Optics sample the held hand and then reopen. A living face
            // lifts one cheek while the other side of the jaw is still set.
            float hold=motion.fold();
            if (machine) {
                alert=Math.max(alert,.74f*gaze.convergence()+.23f*hold);
                skew+=.23f*gaze.follow();
            } else {
                skew+=.27f*gaze.curl()-.11f*motion.turn();
                droop=Math.max(droop,.28f*feeling.swallow());
                wide=Math.max(wide,.41f*gaze.convergence());
            }
        }
        // The same pause narrows a visor, stills paired feelers, or
        // raises the inner half of an organic eye underneath a smile.
        worry=Math.max(worry,.79f*feeling.concern());
        pinch=Mth.clamp(pinch+.22f*feeling.press()-.13f*feeling.smile(),0,1);
        wide = Mth.clamp(wide+.56f*reaction.surprise()-.31f*reaction.inspect(),0,1);
        pinch = Mth.clamp(pinch+.24f*reaction.inspect()+.22f*reaction.retreat(),0,1);
        if (!machine) {
            // The corners recover sooner than the inner lids. Paired appendages
            // keep the tiny one-sided recoil even on a sealed visor.
            joy = Mth.lerp(composure.mask(), joy, .52f);
            droop *= 1-.53f*composure.mask();
            worry = Math.max(worry,.58f*composure.slip());
            soft = Math.max(soft,.63f*composure.settle());
            soft = Math.max(soft,.65f*response.cheek());
            soft = Math.max(soft,.62f*reaction.soften());
            joy = Math.max(joy,.47f*reaction.soften())*(1-.68f*reaction.retreat());
            worry = Math.max(worry,.49f*reaction.retreat());
            worry = Math.max(worry,.47f*response.press());
            pinch = Mth.clamp(pinch+.22f*response.press()-.13f*response.inhale(),0,1);
            soft=Math.max(soft,.69f*feeling.smile());
            joy=Math.max(joy,.59f*feeling.smile())*(1-.44f*feeling.press());
            droop=Math.max(droop,.32f*feeling.swallow());
            if (composure!=NpcGaze.Regulation.STILL) {
                // A forced smile changes the lips before the eye ridge.
                // Let its collapse reach the jaw hinge through speech().
                float hold=composure.mask(), slip=composure.slip();
                joy*=1-.65f*slip;
                soft*=1-.64f*hold;
                worry=Math.max(worry,.63f*hold+.22f*slip);
                if (!talking) speaking*=1-.95f*composure.throat();
            }
        }
        if (machine && near()) {
            // A focus motor sweeps to the next notch and settles there.
            // Stagger reads per device. Short power dips replace facial tics.
            float period = 37 + ((mob.getUUID().hashCode()>>>9)&15);
            float step = ((age + (mob.getUUID().hashCode()&31)) % period) / period;
            float read = Mth.clamp(1 - Math.abs(step-.42f)*4,0,1);
            float load = Math.max(frame.focus(),Math.max(frame.tension(),Math.abs(n.study())));
            // A receiving unit briefly narrows its aperture, then widens it
            // before transmitting. The housing never takes an organic breath.
            alert = Math.max(alert,Math.max(load*read,.86f*response.nod()));
            alert = Math.max(alert,.79f*composure.slip());
            alert = Math.max(alert,reaction.inspect());
            alert = Math.max(alert,.81f*feeling.concern());
            pinch = Mth.lerp(composure.mask(),pinch,.19f) + .32f*composure.brace() - .25f*composure.settle();
            // The focus motor briefly narrows, then opens when the alarm clears.
            pinch = Mth.clamp(pinch - .61f*motion.open() - .15f*motion.exhale()
                    + .44f*response.nod() - .27f*response.inhale(),0,1);
            closed = Math.max(closed,.31f*read*(.25f+.75f*load));
            dx = Mth.clamp(dx + .27f*load*(read-.5f) - .14f*gaze.follow(),-1,1);
        }
        // Pilots, raiders, pets and bosses share rigs without a social
        // memory. Use only the visible vanilla hurt / attack animation.
        if (frame.pose().mood().equals("CALM")) {
            if (mob.hurtTime > 0) {
                pinch = Math.min(1, mob.hurtTime / 5f);
                worry = .8f * pinch;
            } else if (mob.isAggressive()) wrath = .82f;
        }
    }

    // Accumulate both sides of a change in one pass, including on sealed visors.
    // These channels also drive antennae, feelers, gills, caps and jaw hinges.
    private void respond(String mood, float e) {
        switch (mood) {
            case "WITNESS", "FEAR" -> { wide += e; worry += e * .65f; }
            case "HELP" -> { wide += e*.47f; worry += e*.71f; soft += e*.32f; }
            case "HURT" -> { pinch += e; worry += e * .8f; }
            case "LOSS" -> { droop += e; worry += e; }
            case "DELAY" -> { worry += e; droop += e * .35f; }
            case "TIRED" -> droop += e;
            case "ANGER" -> wrath += e;
            case "JOY", "FRIEND", "DELIVERY", "KEPT" -> joy += e;
            case "PRIDE" -> { joy += e*.62f; soft += e*.21f; }
            case "RELIEVED", "AMENDS", "COMFORT", "RESCUE" -> { soft += e; joy += e * .5f; }
            case "LEARNED" -> { wide += e * .6f; joy += e * .35f; }
            case "THINKING" -> { pinch += e * .3f; skew += e * .34f; }
            case "DOUBT" -> { skew += e; worry += e * .54f; }
            case "GUARDED" -> { worry += e*.59f; pinch += e*.16f; }
            case "EMBARRASSED" -> { bashful += e; droop += e * .33f; worry += e * .4f; }
            case "WATCHFUL" -> { alert += e; wide += e * .45f; pinch += e * .23f; }
        }
    }

    /** Positive when opening or reaching, negative when recoiling or wilting. */
    public float spread() {
        return wide + joy * .8f - droop - pinch * .85f - wrath * .5f
                + .32f * frame.laugh() - .3f * frame.sigh() - .37f * bashful + .21f * skew
                + .17f*frame.nuance().release() - .12f*frame.nuance().wince()
                + .14f*frame.attention().brow() + .15f*frame.attention().lift()
                + .51f*frame.attention().motion().open();
    }

    public float tension() { return wide + wrath + pinch + .28f * alert + .16f*frame.nuance().resolve(); }
    public float speech() { return speaking; }
    public float intake() {
        var gaze=frame.attention();
        return Math.max(gaze.feeling().swallow(),Math.max(gaze.response().inhale(),gaze.regulation().brace()));
    }
    public float acknowledge() { return frame.attention().response().nod(); }
    /** A signed trailing contraction. The chin and shoulders are already
     * interpolated, including across interruptions and shared model passes. */
    public float trailing() {
        if (!near() || machine || style==null) return 0;
        var g=frame.attention();
        var motion=g.motion();
        var held=g.regulation();
        float recoil=switch (style) {
            case ANT -> .49f*g.voice().seal()-.39f*g.feeling().press();
            case FUNGUS -> -.42f*g.feeling().concern()+.6f*g.response().nod();
            case MEDUSAN -> .49f*g.response().cheek()-.55f*g.voice().seal();
            case CANOPY -> -.37f*g.response().inhale()+.46f*g.feeling().smile();
            default -> 0;
        };
        return Mth.clamp(recoil + 1.22f*motion.exhale() + .38f*g.feeling().smile()
                - .69f*motion.fold() - .52f*g.feeling().swallow() - .38f*g.accent().breath()
                + .48f*held.settle()+.57f*held.offer()-.41f*held.slip(),-1,1);
    }
    public float gaze() { return dx; }
    /** Asymmetry for paired appendages. The eyes orient before the feelers,
     * fins and gills; the leading side then yields to the approaching torso. */
    public float orient() {
        if (!near()) return 0;
        var gaze = frame.attention();
        // The leading feeler follows a doubtful glance. As the expression
        // softens, the other one opens with the turn of the torso.
        float lead=.24f*gaze.x()*gaze.feeling().press()-.19f*gaze.motion().roll()*gaze.feeling().smile();
        // The quicker antenna leads with the eye. A broad cap or gill
        // follows the already damped head bearing instead.
        if (frame.bearing()!=0 && style!=null) lead+=switch (style) {
            case ANT -> .31f*dx-.19f*frame.bearing();
            case FUNGUS -> -.41f*frame.bearing();
            case MEDUSAN -> -.65f*frame.bearing();
            case CANOPY -> .13f*dx-.37f*frame.bearing();
            default -> -.22f*frame.bearing();
        };
        return Mth.clamp(.58f*gaze.follow() + .39f*gaze.arch() - 1.7f*gaze.motion().turn()+lead,-1,1);
    }
    public float accent() {
        return near() && frame.pose().speaking() ? frame.attention().voice().emphasis() : 0;
    }
    public boolean movesHand() {
        if (!near()) return false;
        if (frame.attention().motion().usesArms() || frame.yawn() > .12f || frame.ponder() > .12f) return true;
        return frame.gesture() > 0 && switch (frame.pose().gesture()) {
            case "POINT", "WAVE", "COMFORT", "FLINCH" -> true;
            default -> false;
        };
    }
    public boolean near() { return frame.detail() == 2; }
    public boolean active() { return frame != null && frame.detail() > 0; }
    public boolean hasFace() { return head != null && style != null && compatible && active(); }

    // Render synchronously in the caller's model pass, with its hurt overlay,
    // alpha, light, UVs and normal transform. Do not keep a borrowed buffer.
    private VertexConsumer vertices;
    private PoseStack.Pose pose;
    private int light, overlay;
    private float r, g, b, a;

    /** Packed model tint in the 1.21 renderer. Preserve alpha for translucent passes. */
    public void draw(PoseStack stack, VertexConsumer out, int light, int overlay, int color) {
        draw(stack, out, light, overlay, ((color >>> 16) & 255) / 255f, ((color >>> 8) & 255) / 255f,
                (color & 255) / 255f, (color >>> 24) / 255f);
    }

    public void draw(PoseStack stack, VertexConsumer out, int light, int overlay,
                     float r, float g, float b, float a) {
        if (!hasFace() || !head.visible || head.skipDraw) return;
        stack.pushPose();
        head.translateAndRotate(stack);
        vertices = out;
        pose = stack.last();
        this.light = light;
        this.overlay = overlay;
        this.r = r;
        this.g = g;
        this.b = b;
        this.a = a;
        switch (style) {
            case LUNAR -> lunar();
            case ANT, CANOPY, FUNGUS -> proxima();
            case MEDUSAN -> {
                pair(2, .94f, 4.2f, 1.9f, 1.5f);
                mouth(2.19f, 4, 1.7f, .38f, true);
                if (near() && closed < 1) {
                    // The near cheek lights first while listening, then both
                    // contract with the bell before a reply.
                    var reaction=frame.attention().reaction();
                    float glow = .68f + .3f * joy - .38f * droop + .28f*acknowledge()
                            +.28f*reaction.surprise()-.31f*reaction.inspect();
                    for (int s=-1;s<=1;s+=2) {
                        var held=frame.attention().regulation();
                        // One cheek dims first. Both draw in toward the bell
                        // on contraction and spread again on the exhale.
                        float bias=s*Mth.clamp(2*frame.attention().curl(),-1,1);
                        float shade = Mth.clamp(glow+s*.21f*orient()-.33f*intake()
                                -.41f*(1-bias)*held.slip()+.19f*held.settle(),.18f,1);
                        pixel(s*(3.38f-.33f*held.throat()),1.6f+.32f*held.throat(),4,.54f+.22f*acknowledge(),
                                (.39f+.24f*intake()+.21f*reaction.soften())*(1-closed),shade);
                    }
                }
            }
            case MARS -> {
                base(0, -5.5f, 4, 9, 3);
                pair(2.45f, -5.45f, 4, 1.7f, 1.65f);
                speaker(-2.5f, 6);
            }
            case EVA, PILOT, EXCHANGE, BROKER -> {
                boolean exchange = style == Style.EXCHANGE || style == Style.BROKER;
                base(0, -5.5f, 4, exchange ? 8 : 10, 3);
                pair(2.5f, -5.45f, 4, 2.45f, 1.3f);
                speaker(-2.5f, 6);
            }
            case SITE, VENT -> {
                base(0, -4, 3.5f, 7, 3);
                if (style == Style.VENT) pair(1.85f, -4.58f, 3.5f, 2.1f, 1.07f);
                else pair(1.85f, -4.23f, 3.5f, 1.95f, 1.4f);
            }
            case VENUS -> {
                base(0, -4.5f, 4.75f, 9, 2);
                pair(2.3f, -4.5f, 4.75f, 2.6f, 1);
                pixel(0, -4.5f, 4.79f, .4f+.23f*intake(), 2-.64f*acknowledge(), .65f + speaking * .35f);
            }
            case WARDEN -> scanner(-3.5f, 6, 5, 2);
            case SENTRY -> scanner(-2, 3.5f, 11, 2);
            case MERCURY -> scanner(.25f, 3, 7, 2.5f);
            case MENDER -> {
                base(0, -2, 3.5f, 7, 2);
                for (int i = -1; i <= 1; i++)
                    lens(i * 2.25f, -2 + Math.abs(i) * .25f * (worry - joy),
                            3.5f, 1.2f, 1.15f, i);
            }
            case PATROL, GATHERER, PRIEST, ECHO, PRELATE -> well();
        }
        pose = null;
        vertices = null;
        stack.popPose();
    }

    private void lunar() {
        float cy = -5.67f;
        base(0, -6.15f, 4, 7, 3);
        base(0, -2.25f, 4, 4, 1);
        var held=frame.attention().regulation();
        float tilt = .52f * (worry - wrath) + .17f * joy + .32f*held.mask();
        float brow = cy - 1.38f - .14f * wide + .36f * (wrath + pinch) + .3f * droop;
        brow += .3f*closed;
        for (int side = -1; side <= 1; side += 2) {
            float cx = side * 1.9f;
            float closure = frame.eyeBlink(side);
            float lid = Mth.clamp(1 - .56f * droop - .78f * pinch - .46f * joy
                    - .35f * wrath - .28f * soft + .25f * wide - side * .35f * skew
                    + .51f*held.mask() - .16f*held.throat(), .14f, 1.25f) * (1 - closure);
            float y = cy + .35f * (1 - lid);
            // A heavy, almost joined lunar ridge.
            float segment = 1.64f;
            float thickness = .68f;
            float browY = brow + side * .39f * skew - .38f*frame.attention().brow(side) + .15f*closure;
            pixel(cx - side * segment * .5f, browY - tilt * .5f, 4, segment, thickness, .32f);
            pixel(cx + side * segment * .5f, browY + tilt * .5f, 4, segment, thickness, .32f);
            float open=ease(lid,.07f,.35f);
            if (open<1) arc(cx, y, 4, 2, .16f, (.53f*joy-.14f)*(1-open));
            if (open==0) continue;
            float h = .22f + lid * 1.4f;
            pixel(cx, y, 4.02f, 2.08f, h*open, 1);
            float irisX = cx + .44f * frame.eyeX(side) - side * .06f;
            float irisY = y + .15f * lid * dy;
            float pupil=1.07f-.23f*frame.attention().reaction().surprise();
            pixel(irisX, irisY, 4.04f, pupil, .78f * h*open, .12f);
            if (near() && lid>.42f)
                pixel(irisX-.28f,irisY-.18f,4.08f,.43f,.42f*ease(lid,.42f,.68f),1);
        }
        mouth(-2.12f, 4, 4.1f, .45f, true);
    }

    private void proxima() {
        boolean canopy = style == Style.CANOPY;
        boolean ant = style == Style.ANT;
        // The half-size pack expands a one-texel eye to two model units.
        // Paint that whole UV band before moving either eyelid.
        base(0, canopy ? -4 : -4.5f, 4, 8, canopy ? 4 : 3);
        if (ant) pair(1.92f, -4.92f, 4, 2.1f, 1.36f);
        else pair(1.92f, -4.42f, 4, canopy ? 1.94f : 1.61f, canopy ? 1.85f : 1.59f);
        if (ant) {
            quad(0, -1.5f, 4, 2, 1, 11.5f / 128, 15.5f / 64, 1);
        } else if (canopy) {
            base(0, -1.5f, 4, 2, 1);
        }
        mouth(-1.56f, 4, ant ? 2.3f : 2.8f, .46f, false);
    }

    private void well() {
        // Each of these lenses is already a raised cuboid in WellMeshes.
        switch (style) {
            case PATROL, GATHERER -> {
                if (style == Style.GATHERER) {
                    base(-2, -4, 8, 2, 2);
                    lens(-2, -4, 8, 1.72f, 1.6f, -1);
                } else {
                    base(-2, -4.5f, 6, 2, 1);
                    lens(-2, -4.5f, 6, 1.86f, .95f, -1);
                }
                base(2, -4.5f, 6, 2, 1);
                lens(2, -4.5f, 6, 1.86f, .95f, 1);
                speaker(-1.5f, 6);
            }
            case PRELATE -> scanner(-3.5f, 7, 2, 1);
            default -> scanner(-4.5f, 6, style == Style.PRIEST ? 6 : 4, 1);
        }
    }

    private void pair(float x, float y, float z, float width, float height) {
        lens(-x, y, z, width, height, -1);
        lens(x, y, z, width, height, 1);
    }

    private void lens(float x, float y, float z, float w, float h, int side) {
        float closure = machine ? closed : frame.eyeBlink(side);
        var held=frame.attention().regulation();
        float bias=side*Mth.clamp(2*frame.attention().curl(),-1,1);
        float effort=machine?0:.43f*held.mask()-.14f*(1-bias)*held.slip();
        float lid = Mth.clamp(1 + .21f * wide - .54f * droop - .29f * soft - .4f * wrath
                - .7f * pinch - .35f * joy - side * .37f * skew + effort, .12f, 1.22f) * (1 - closure);
        float lift = .33f * h * (worry - wrath);
        if (style == Style.ANT) lift -= .19f;
        y += .12f * h * (dy + droop - wide + side * 1.19f * skew - frame.attention().brow(side));
        x += .18f * w * dx;
        if (machine) {
            // The mender's central sensor stays open to track the subject. Its
            // two outer shutters take turns sampling, never forming a smile.
            float lock = side==0 ? 1 : 1 - .36f*alert*(1+side*dx);
            lock *= 1 - .49f*frame.attention().convergence()*Math.abs(side);
            lock = Mth.clamp(lock+.18f*intake()-.36f*acknowledge()*Math.abs(side),.1f,1);
            var reaction=frame.attention().reaction();
            lock=Mth.clamp(lock+.27f*reaction.soften()-.29f*reaction.inspect()*Math.abs(side),.1f,1);
            if (side!=0) lock=Mth.clamp(lock-.37f*(1-bias)*held.slip()+.44f*held.settle(),.1f,1);
            float aperture = h * Mth.clamp(lid*lock+.14f*speaking,side==0 && closed<1 ? .45f : .12f,1.15f);
            pixel(x,y,z,w,aperture,.55f+.38f*lock);
            if (aperture>.38f) {
                pixel(x+.21f*w*dx,y,z+.04f,.29f*w,aperture,.17f);
                if (near()) pixel(x+.21f*w*dx,y,z+.08f,.13f*w,.67f*aperture,.76f+.24f*alert);
            }
            return;
        }
        float open=ease(lid,.07f,.36f);
        if (open==0) {
            arc(x, y, z, w, .56f + .44f * joy - .23f * closure, .46f*joy-.12f);
            return;
        }
        float height = Mth.lerp(open,.38f,h*lid);
        float brightness = Mth.lerp(open,.56f+.44f*joy-.23f*closure,1-.27f*droop-.15f*bashful);
        // Sealed pilots and traders have no mouth. A one-sided hesitation
        // travels across the visor, followed by a short dip in both lenses.
        if (style==Style.EVA || style==Style.PILOT || style==Style.EXCHANGE || style==Style.BROKER
                || style==Style.MARS || style==Style.VENUS || style==Style.SITE || style==Style.VENT) {
            brightness=Mth.clamp(brightness-.25f*(1-bias)*held.slip()-.18f*held.throat()
                    +.21f*held.settle(),.19f,1);
            lift+=h*(.21f*held.mask()-.25f*held.throat());
        }
        // Inner and outer halves shear in opposite directions. The lit
        // aperture pinches at the bridge in anger, lifts there with concern.
        float bend=(.46f*joy-.12f)*(1-open);
        // Fold each half into the closed arc as it narrows. Leave no exposed
        // atlas pixels or suddenly displaced iris at the blink threshold.
        for (int s=-1;s<=1;s+=2) {
            float offset=s*side*lift*.5f*open;
            float shade=brightness*(s==side ? 1-.16f*open : 1);
            if (open==1) pixel(x+s*w*.25f,y+offset,z,w*.5f,height,shade);
            else {
                pixel(x+s*w*.1375f,y+offset,z,w*.275f,height,shade);
                pixel(x+s*w*.3875f,y+offset+bend,z,w*.225f,height,shade);
            }
        }
        if (height > .52f) {
            float irisX = x + w * .21f * frame.eyeX(side) - side * w * .09f;
            float irisY = y + .14f*height*dy;
            pixel(irisX, irisY, z + .04f, w * (.36f - .1f * wide), height * .63f*ease(height,.52f,.74f), .16f);
            if (near() && height>.84f)
                pixel(irisX-.14f,irisY-.19f,z+.08f,.29f,.32f*ease(height,.84f,1.15f),1);
        }
    }

    private void mouth(float y, float z, float width, float stroke, boolean dark) {
        var n = frame.nuance();
        var feeling=frame.attention().feeling();
        float press=Math.max(feeling.press(),Math.max(frame.attention().response().press(),.77f*frame.attention().reaction().retreat()));
        float open = frame.pose().inConversation() || frame.pose().speaking() ? speaking
                : Math.max(.78f * wide * (1-.64f*n.resolve()), speaking)*(1-.67f*press);
        stroke *= 1-.3f*press*(1-open);
        y += .12f*n.tremor()+.1f*feeling.swallow();
        float bend = joy * -.5f + (droop + pinch + wrath * .7f) * .46f - bashful * .25f;
        float crooked = skew * .22f + bashful * .18f;
        var held=frame.attention().regulation();
        float tuck=Math.max(held.throat(),.74f*frame.attention().voice().seal());
        y-=.32f*tuck;
        stroke*=1-.24f*tuck;
        float gratitude = frame.grief()*frame.warmth()*n.side()*(.76f+1.25f*n.gratitude());
        float ink = dark ? .23f : .73f;
        float round = frame.speech()>0 ? frame.attention().voice().round() : 0;
        float w = width * (1 - open * .24f - .22f * Math.abs(skew) - .19f*round + .12f*press);
        w*=1+.13f*held.mask()-(style==Style.ANT?.39f:.23f)*tuck;
        float u = style == Style.CANOPY ? 13.5f / 128 : style.u;
        float v = style == Style.CANOPY ? 9.5f / 64 : style.v;
        quad(0, y, z + .04f, w * .62f, stroke + open * .8f + frame.yawn() * .23f, u, v, ink);
        for (int s = -1; s <= 1; s += 2) {
            float offset = bend*.75f - s*(gratitude*.19f + crooked) - .34f*frame.attention().corner(s);
            float bias=s*Mth.clamp(2*frame.attention().curl(),-1,1);
            offset=Mth.lerp(held.mask(),offset,-.24f-.19f*bias);
            offset=Mth.lerp(held.slip(),offset,.1f-.31f*bias)*(1-.61f*tuck);
            float corner=stroke+Math.min(.65f,Math.abs(offset))*.77f;
            float limit=Math.min(.65f,(stroke+corner)*.5f-.025f);
            quad(s*w*.405f,y+Mth.clamp(offset,-limit,limit),z+.04f,w*.19f,corner,u,v,ink);
        }
    }

    private void arc(float x, float y, float z, float width, float shade, float bend) {
        pixel(x, y, z, width * .55f, .38f, shade);
        for (int s = -1; s <= 1; s += 2)
            pixel(x + s * width * .3875f, y + bend, z, width * .225f, .38f, shade);
    }

    private void scanner(float y, float z, float w, float h) {
        base(0, y, z, w, h);
        float shutter = machine ? closed : frame.eyeBlink(0);
        var reaction=frame.attention().reaction();
        var held=frame.attention().regulation();
        float aperture = (1 - shutter) * Mth.clamp(1 - .45f * droop - .65f * pinch - .4f * wrath
                + .15f * wide + .19f*reaction.surprise() - .24f*reaction.inspect(),0,1.22f);
        float gy = y + dy * h * .12f;
        float cx = dx * w * .26f;
        float bright = .24f + aperture * .54f + .12f * speaking + .22f*acknowledge() - .14f*intake();
        float angle = h * .21f * (worry + joy - wrath);
        float band = Math.max(.19f, h * .23f);
        for (int side = -1; side <= 1; side += 2) {
            float line = gy + side * skew * .19f * h - frame.attention().brow(side)*.075f*h;
            float bias=side*Mth.clamp(2*frame.attention().curl(),-1,1);
            float light = Mth.clamp(bright - .13f * side * skew + .12f * alert - .19f * bashful
                    -.29f*(1-bias)*held.slip()+.18f*held.settle(), .14f, 1);
            pixel(side * w * .13f, line - angle * .5f, z, .26f * w, band, light);
            pixel(side * w * .34f, line + angle * .5f, z, .16f * w, band, light);
        }
        if (aperture<=0) return;
        if (machine) {
            // A narrow rangefinder on alert, a wider, stable band after a
            // successful check. Retain its own lens rather than drawing eyes.
            float width = w*Mth.clamp(.23f - .09f*alert + .13f*frame.nuance().release()
                    + .095f*frame.attention().motion().exhale() + .09f*accent() + .15f*intake() - .1f*acknowledge()
                    + .09f*reaction.surprise() + .08f*reaction.soften()
                    + .068f*frame.attention().feeling().smile() - .049f*frame.attention().feeling().press()
                    + .11f*held.mask() - .19f*held.throat() + .14f*held.settle()
                    - .14f*frame.attention().convergence() + .055f*frame.attention().warmth(),.07f,.46f);
            float height = h*.76f*aperture;
            pixel(cx,gy,z+.04f,width,height,.96f);
            pixel(cx,gy,z+.08f,width*.43f,height,.19f);
            if (near()) {
                float sweep = cx+.23f*width*frame.attention().follow();
                pixel(sweep,gy,z+.12f,width*.18f,height*.77f,.73f+.27f*alert);
            }
            return;
        }
        float curve=ease(joy,.32f,.74f);
        float span=w*(.26f+.12f*curve);
        float thickness=Mth.lerp(curve,h*.81f,.38f)*aperture;
        pixel(cx,gy-.12f*curve,z+.04f,span*.55f,thickness,.97f);
        for (int s=-1;s<=1;s+=2)
            pixel(cx+s*span*.3875f,gy+(h*.22f-.12f)*curve,z+.04f,span*.225f,thickness,.97f);
        if (curve<1) pixel(cx+dx*.13f,gy,z+.08f,w*.105f,h*.59f*aperture*(1-curve),.16f);
    }

    private void speaker(float y, float z) {
        if (!near() || !frame.pose().speaking() || speaking <= .01f) return;
        float shape = frame.attention().voice().round();
        float lead=frame.attention().voice().seal();
        for (int i = -1; i <= 1; i++) {
            float amplitude = i==0 ? .78f+.15f*shape : .47f-.21f*shape+i*orient()*.1f;
            pixel(i*(.67f-.14f*shape),y,z,.34f,(.19f+speaking*amplitude)*ease(speaking,.01f,.14f),
                    .94f-.32f*lead);
        }
    }

    private void base(float x, float y, float z, float w, float h) {
        quad(x, y, z, w, h, style.baseU, style.baseV, 1);
    }

    private void pixel(float x, float y, float z, float w, float h, float value) {
        quad(x, y, z + .04f, w, h, style.u, style.v, value);
    }

    private void quad(float x, float y, float z, float w, float h, float u, float v, float value) {
        float x0 = (x - .5f * w) / 16, x1 = (x + .5f * w) / 16;
        float y0 = (y - .5f * h) / 16, y1 = (y + .5f * h) / 16;
        // A fading glint can round to a line at the frame of closure.
        if (x1<=x0 || y1<=y0) return;
        float depth = -(z + .04f) / 16;
        // Non-zero UV area for shader tangent generation, all within one texel.
        float d = 1f / 2048;
        vertex(x0, y0, depth, u - d, v - d, value);
        vertex(x0, y1, depth, u - d, v + d, value);
        vertex(x1, y1, depth, u + d, v + d, value);
        vertex(x1, y0, depth, u + d, v - d, value);
    }

    private void vertex(float x, float y, float z, float u, float v, float value) {
        vertices.vertex(pose.pose(), x, y, z).color(r * value, g * value, b * value, a)
                .uv(u, v).overlayCoords(overlay).uv2(light).normal(pose.normal(), 0, 0, -1).endVertex();
    }
}
