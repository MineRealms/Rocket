package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.client.flight.ClientFlightState;
import cn.minerealms.ImmersiveAstra.dimension.SpaceDimension;
import cn.minerealms.ImmersiveAstra.flight.FlightMath;
import cn.minerealms.ImmersiveAstra.flight.AscentProfile;
import cn.minerealms.ImmersiveAstra.venus.VenusContent;
import cn.minerealms.ImmersiveAstra.venus.VenusUnderground;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.TickEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

@Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AltitudeVisuals {
    private static double anchorX;
    private static double anchorZ;
    private static boolean anchored;
    private static final DimensionSpecialEffects EARTH_ORBIT_EFFECTS = new RocketEffects();
    private static final DimensionSpecialEffects VENUS_EFFECTS = new VenusEffects();

    private AltitudeVisuals() {}

    public static DimensionSpecialEffects earthOrbitEffects() { return EARTH_ORBIT_EFFECTS; }

    public static DimensionSpecialEffects venusEffects() { return VENUS_EFFECTS; }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void registerEffects(RegisterDimensionSpecialEffectsEvent event) {
        event.register(ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), new RocketEffects());
        event.register(ResourceLocation.fromNamespaceAndPath(IA.MODID, "space_type"), new RocketEffects());
    }

    private static boolean spacePass() {
        return Minecraft.getInstance().level != null
                && EarthOrbitVisuals.orbit(Minecraft.getInstance().level.dimension());
    }

    private static boolean supportedPass() {
        var level = Minecraft.getInstance().level;
        return level != null && !VenusContent.VENUS.equals(level.dimension())
                && (EarthOrbitVisuals.supported(level.dimension()) || ShaderpackBridge.managedGcyrSky(level.dimension()));
    }

    private static double height(Camera camera) {
        var player = Minecraft.getInstance().player;
        if (player != null && player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity cabin)
            return EarthOrbitVisuals.elevatorAscentCoordinate();
        return ClientStationScene.active()||ShaderpackBridge.lunarSurface(Minecraft.getInstance().level.dimension())?ClientFlightState.transitionAltitude():EarthOrbitVisuals.altitude(camera.getPosition().y, Minecraft.getInstance().level.dimension());
    }

    @Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class Viewport {
        private Viewport() {}

        @SubscribeEvent
        public static void fogColor(ViewportEvent.ComputeFogColor event) {
            if (!PlanetVisuals.clearView(event.getCamera())) return;
            var level = Minecraft.getInstance().level;
            var profile = PlanetVisuals.profile(level);
            if (profile != null) {
                if (ShaderpackBridge.isActive() || !level.canSeeSky(event.getCamera().getBlockPosition())) return;
                var fog = PlanetVisuals.rgb(profile.fog()).mul(Mth.lerp(PlanetVisuals.daylight(level), 0.35f, 1f));
                event.setRed(fog.x);
                event.setGreen(fog.y);
                event.setBlue(fog.z);
                return;
            }
            if (level != null && VenusContent.VENUS.equals(level.dimension())) {
                if (VenusUnderground.isCave(level.getBiome(event.getCamera().getBlockPosition()))) return;
                if (event.getCamera().getEntity() instanceof net.minecraft.world.entity.LivingEntity viewer
                        && (viewer.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)
                        || viewer.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS))) return;
                event.setRed(0.83f);
                event.setGreen(0.51f);
                event.setBlue(0.22f);
                return;
            }
            if (!supportedPass() || ShaderpackBridge.isActive()) return;
            if (ClientStationScene.active() || ShaderpackBridge.lunarSurface(Minecraft.getInstance().level.dimension())) {
                event.setRed(0);
                event.setGreen(0);
                event.setBlue(0);
                return;
            }
            float weight = AtmosphereRenderer.darkness(height(event.getCamera()));
            event.setRed(Mth.lerp(weight, event.getRed(), 0.055f));
            event.setGreen(Mth.lerp(weight, event.getGreen(), 0.09f));
            event.setBlue(Mth.lerp(weight, event.getBlue(), 0.15f));
        }

        @SubscribeEvent
        public static void fogDistance(ViewportEvent.RenderFog event) {
            var level = Minecraft.getInstance().level;
            if (level == null || event.getType() != FogType.NONE) return;
            if (ShaderpackBridge.vacuum(level.dimension())) {
                if (event.getCamera().getEntity() instanceof net.minecraft.world.entity.LivingEntity viewer
                        && (viewer.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)
                        || viewer.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS))) return;
                event.setNearPlaneDistance(1_000_000);
                event.setFarPlaneDistance(2_000_000);
                event.setCanceled(true);
                return;
            }
            if (!supportedPass() || ShaderpackBridge.isActive()) return;
            float weight = FlightMath.smoothRange(AscentProfile.referenceHeight(height(event.getCamera()),
                    ClientFlightState.transitionAltitude()), 180, 1120);
            if (weight <= 0) return;
            float far = Mth.lerp(weight, event.getFarPlaneDistance(), Math.max(1024, event.getFarPlaneDistance()));
            event.setNearPlaneDistance(Math.max(0.25f, Mth.lerp(weight, event.getNearPlaneDistance(), far * 0.35f)));
            event.setFarPlaneDistance(far);
            event.setCanceled(true);
        }
    }

    @Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class WorldRender {
        private WorldRender() {}

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            anchored = false;
            ShaderpackBridge.resetContinuity();
            Minecraft.getInstance().execute(VenusEffects::closeSky);
        }

        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent event) {
            if (event.phase == TickEvent.Phase.END) AtmosphereRenderer.tickClock();
        }

        @SubscribeEvent
        public static void planet(RenderLevelStageEvent event) {
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
            Camera camera = event.getCamera();
            var vista=AtmosphereRenderer.cabin(camera.getPosition());
            if(vista!=null&&!ShaderpackBridge.isActive()&&OrbitShaders.sky()!=null){
                float t=event.getPartialTick();
                var pose=event.getPoseStack();
                pose.pushPose();
                try(RenderState ignored=new RenderState()){
                    pose.mulPose(vista.sceneRotation(t));
                    AtmosphereRenderer.render(pose,ClientFlightState.transitionAltitude(),t,1);
                }finally{pose.popPose();}
                return;
            }
            var level = Minecraft.getInstance().level;
            if (PlanetVisuals.profile(level) != null && OrbitShaders.sky() != null) {
                if (!ShaderpackBridge.isActive() && PlanetVisuals.clearView(camera)) {
                    try (RenderState ignored = new RenderState()) {
                        AtmosphereRenderer.render(event.getPoseStack(), camera.getPosition().y, event.getPartialTick(), 1);
                    }
                }
                return;
            }
            if (level != null && VenusContent.VENUS.equals(level.dimension())) {
                VenusEffects.drawSky(event.getPoseStack(), camera);
                return;
            }
            if (!supportedPass() || ShaderpackBridge.isActive()) return;
            if (camera.getEntity() == null) return;
            double h = height(camera);
            if (!Double.isFinite(h)) return;
            double reference = AscentProfile.referenceHeight(h, ClientFlightState.transitionAltitude());
            float skyWeight = spacePass() || ClientStationScene.active() ? 1 : FlightMath.smoothRange(reference, 180, 800);
            if (skyWeight > 0 && camera.getFluidInCamera() == FogType.NONE) {
                try (RenderState ignored = new RenderState()) {
                    AtmosphereRenderer.render(event.getPoseStack(), h, event.getPartialTick(), skyWeight);
                }
            }
            if (!anchored || (!spacePass() && h < 180)) {
                anchorX = camera.getPosition().x;
                anchorZ = camera.getPosition().z;
                anchored = true;
            }
            float alpha = ClientStationScene.active() || ShaderpackBridge.lunarSurface(Minecraft.getInstance().level.dimension())
                    ? 0 : FlightMath.smoothRange(reference, 240, 640);
            if (alpha <= 0.005f) return;
            try (RenderState ignored = new RenderState()) {
                OrbitalTerrainRenderer.render(event.getPoseStack(), camera.getPosition(), h, anchorX, anchorZ, alpha,
                        event.getPartialTick());
            }
        }
    }

    private static final class RocketEffects extends DimensionSpecialEffects.OverworldEffects {

        @Override
        public void adjustLightmapColors(ClientLevel level,float partialTick,float skyDarken,float blockFlicker,
                                         float skyLight,int block,int sky,Vector3f colors){
            if(!ClientStationScene.active())return;
            // Match the reference horizontal solar panel while preserving independent lamp light.
            float direct=LightTexture.getBrightness(level.dimensionType(),sky)*ClientStationScene.groundLight();
            float lamp=LightTexture.getBrightness(level.dimensionType(),block)*blockFlicker;
            colors.set(lamp+direct,lamp*((lamp*.6f+.4f)*.6f+.4f)+direct,lamp*(lamp*lamp*.6f+.4f)+direct);
            colors.mul(.96f).add(.03f,.03f,.03f);
            float darkness=Minecraft.getInstance().gameRenderer.getDarkenWorldAmount(partialTick);
            colors.mul(1-.3f*darkness,1-.4f*darkness,1-.4f*darkness);
        }

        @Override
        public boolean renderSky(ClientLevel level, int ticks, float partialTick, PoseStack pose, Camera camera,
                                 Matrix4f projection, boolean foggy, Runnable setupFog) {
            return EarthOrbitVisuals.orbit(level.dimension())||ShaderpackBridge.managedGcyrSky(level.dimension());
        }

        @Override
        public boolean renderClouds(ClientLevel level, int ticks, float partialTick, PoseStack pose,
                                    double camX, double camY, double camZ, Matrix4f projection) {
            if (ShaderpackBridge.vacuum(level.dimension())) return true;
            return (EarthOrbitVisuals.supported(level.dimension())||ShaderpackBridge.lunarSurface(level.dimension()))
                    && (EarthOrbitVisuals.orbit(level.dimension()) || ShaderpackBridge.lunarSurface(level.dimension())
                    || AscentProfile.clouds(EarthOrbitVisuals.weatherAltitude(camY)) <= 0.001f);
        }

        @Override
        public boolean renderSnowAndRain(ClientLevel level, int ticks, float partialTick, LightTexture light,
                                         double camX, double camY, double camZ) {
            if (ShaderpackBridge.vacuum(level.dimension())) return true;
            return (EarthOrbitVisuals.supported(level.dimension())||ShaderpackBridge.lunarSurface(level.dimension()))
                    && (EarthOrbitVisuals.orbit(level.dimension()) || ShaderpackBridge.lunarSurface(level.dimension()) || EarthOrbitVisuals.weatherAltitude(camY) > 256);
        }

        @Override
        public boolean tickRain(ClientLevel level, int ticks, Camera camera) {
            if (ShaderpackBridge.vacuum(level.dimension())) return true;
            return (EarthOrbitVisuals.supported(level.dimension())||ShaderpackBridge.lunarSurface(level.dimension()))
                    && (EarthOrbitVisuals.orbit(level.dimension()) || ShaderpackBridge.lunarSurface(level.dimension())
                    || EarthOrbitVisuals.weatherAltitude(camera.getPosition().y) > 256);
        }

    }

    private static final class VenusEffects extends DimensionSpecialEffects.OverworldEffects {
        private static final int HORIZON = 0xffbf63;
        private static final int ZENITH = 0xe88a35;
        private static final int BELOW = 0xd48238;
        private static final int RADIUS = 64;
        private static final Matrix4f SKY_MODEL_VIEW = new Matrix4f();
        private static VertexBuffer skyMesh;

        @Override
        public boolean renderSky(ClientLevel level, int ticks, float partialTick, PoseStack pose, Camera camera,
                                 Matrix4f projection, boolean foggy, Runnable setupFog) {
            return true;
        }

        private static void drawSky(PoseStack pose, Camera camera) {
            if (camera.getFluidInCamera() != FogType.NONE
                    || (camera.getEntity() instanceof net.minecraft.world.entity.LivingEntity viewer
                    && (viewer.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)
                    || viewer.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS)))) return;
            var shader = GameRenderer.getPositionColorShader();
            if (shader == null) return;

            float[] color = RenderSystem.getShaderColor();
            float red = color[0], green = color[1], blue = color[2], alpha = color[3];
            try (RenderState ignored = new RenderState()) {
                RenderSystem.disableDepthTest();
                RenderSystem.depthMask(false);
                RenderSystem.disableCull();
                RenderSystem.disableBlend();
                RenderSystem.setShaderColor(1, 1, 1, 1);

                if (skyMesh == null) skyMesh = uploadSky();
                skyMesh.bind();
                SKY_MODEL_VIEW.set(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
                skyMesh.drawWithShader(SKY_MODEL_VIEW, RenderSystem.getProjectionMatrix(), shader);
            } finally {
                VertexBuffer.unbind();
                RenderSystem.setShaderColor(red, green, blue, alpha);
            }
        }

        private static VertexBuffer uploadSky() {
            BufferBuilder builder = Tesselator.getInstance().getBuilder();
            builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (int face = 0; face < 4; face++) {
                side(builder, face, 0, RADIUS, HORIZON, ZENITH);
                side(builder, face, -RADIUS, 0, BELOW, HORIZON);
            }
            cap(builder, RADIUS, ZENITH);
            cap(builder, -RADIUS, BELOW);
            var mesh = new VertexBuffer(VertexBuffer.Usage.STATIC);
            mesh.bind();
            try {
                mesh.upload(builder.end());
                return mesh;
            } catch (RuntimeException | Error failure) {
                mesh.close();
                throw failure;
            }
        }

        private static void closeSky() {
            if (skyMesh != null) {
                skyMesh.close();
                skyMesh = null;
            }
        }

        private static void side(BufferBuilder buffer, int face, int bottom, int top, int bottomColor, int topColor) {
            corner(buffer, face, bottom, bottomColor);
            corner(buffer, face + 1, bottom, bottomColor);
            corner(buffer, face + 1, top, topColor);
            corner(buffer, face, top, topColor);
        }

        private static void cap(BufferBuilder buffer, int y, int color) {
            for (int corner = 0; corner < 4; corner++) corner(buffer, corner, y, color);
        }

        private static void corner(BufferBuilder buffer, int corner, int y, int color) {
            int x = (corner & 1) == 0 ? -RADIUS : RADIUS;
            int z = (corner & 2) == 0 ? -RADIUS : RADIUS;
            if ((corner & 2) != 0) x = -x;
            buffer.vertex(x, y, z).color(color >> 16 & 255, color >> 8 & 255, color & 255, 255).endVertex();
        }
    }

    private static final class RenderState implements AutoCloseable {
        private final boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST), blend = GL11.glIsEnabled(GL11.GL_BLEND);
        private final boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE), mask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        private final ShaderInstance shader = RenderSystem.getShader();
        private final int texture = RenderSystem.getShaderTexture(0);
        private final int texture1 = RenderSystem.getShaderTexture(1);
        private final int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        private final int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        @Override public void close() {
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            RenderSystem.depthMask(mask);
            RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            RenderSystem.setShader(shader != null ? () -> shader : GameRenderer::getPositionColorShader);
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.setShaderTexture(1, texture1);
        }
    }
}
