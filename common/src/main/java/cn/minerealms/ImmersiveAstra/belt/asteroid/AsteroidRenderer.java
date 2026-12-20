package cn.minerealms.ImmersiveAstra.belt.asteroid;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import cn.minerealms.ImmersiveAstra.belt.vessel.WindowDepth;
import cn.minerealms.ImmersiveAstra.client.render.PlanetVisuals;
import cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge;
import cn.minerealms.ImmersiveAstra.expedition.BeltField;
import org.joml.Vector3f;
import cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class AsteroidRenderer extends EntityRenderer<AsteroidEntity> {
    private static final int MAX_ROCKS = 48, MAX_DETAIL_SECTIONS = 384;
    private static final double FINE_RANGE_SQUARED = 56 * 56, MEDIUM_RANGE_SQUARED = 160 * 160;
    private static final long EXPIRY = TimeUnit.SECONDS.toNanos(20);
    private static final ThreadPoolExecutor BAKERS = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(8), task -> {
                Thread thread = new Thread(task, "Immersive Astra asteroid meshes");
                thread.setDaemon(true);
                return thread;
            });
    private static final String[] MATERIALS = { "carbon_crust", "silicate_crust", "meteoric_iron",
            "frost_breccia", "void_breccia", "carbon_seam", "olivine_seam", "nickel_seam",
            "ice_seam", "resonant_seam" };
    // Each corner uses one bit per axis, in Direction order. All six faces wind outwards.
    private static final int[][] CORNERS = {
            {4, 0, 1, 5}, {2, 6, 7, 3}, {1, 0, 2, 3},
            {4, 5, 7, 6}, {0, 4, 6, 2}, {5, 1, 3, 7}
    };
    // Each corner touches three axis directions, two tangent to the drawn face.
    private static final int[] OCCLUDERS = new int[8];
    static {
        for (int i = 0; i < 8; i++)
            OCCLUDERS[i] = 1 << (4 + (i & 1)) | 1 << (i >> 1 & 1) | 1 << (2 + (i >> 2 & 1));
    }
    private final int[] lightmap = new int[6 * 64], brightness = new int[6 * 64];
    private final Vector3f lastSun = new Vector3f();
    private boolean lastShaderpack;
    private static AsteroidRenderer live;

    static { BAKERS.allowCoreThreadTimeOut(true); }

    private final LinkedHashMap<UUID, Cache> meshes = new LinkedHashMap<>(16, .75f, true);
    private final LinkedHashMap<AsteroidMesh.Section, Boolean> detail = new LinkedHashMap<>(16, .75f, true);
    private final TextureAtlasSprite[] sprites = new TextureAtlasSprite[MATERIALS.length + 1];
    private final VertexWriter vertices;
    private ClientLevel level;
    private Frustum frustum;
    private Object atlasEpoch;
    private long nextSweep;

    public AsteroidRenderer(EntityRendererProvider.Context context, VertexWriter vertices) {
        super(context);
        this.vertices = vertices;
        if (live != null) live.clear();
        live = this;
    }

    @FunctionalInterface
    public interface VertexWriter {
        void write(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z,
                   float u, float v, int light, float nx, float ny, float nz, int shade);
    }

    @Override public ResourceLocation getTextureLocation(AsteroidEntity entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }

    @Override
    public boolean shouldRender(AsteroidEntity entity, Frustum frustum, double x, double y, double z) {
        this.frustum = frustum;
        var rock = entity.rock();
        if (rock == null) return false;
        double cx = rock.x() + .5, cy = rock.y() + .5, cz = rock.z() + .5;
        double dx = x - cx, dy = y - cy, dz = z - cz;
        double radius = entity.extent() + .5;
        return entity.shouldRenderAtSqrDistance(dx * dx + dy * dy + dz * dz)
                && frustum.isVisible(new AABB(cx - radius, cy - radius, cz - radius,
                cx + radius, cy + radius, cz + radius));
    }

    @Override
    public void render(AsteroidEntity entity, float yaw, float partial, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        var mc = Minecraft.getInstance();
        draw(entity, pose, buffers, mc.gameRenderer.getMainCamera().getPosition(), false, PlanetVisuals.sunDirection(mc.level));
    }

    /** The cockpit lives in another level. Use its inverse ship transform and never
     * register an exterior body as a collidable entity in the interior level. */
    public static boolean cabin(long key, Vec3 origin, PoseStack pose, MultiBufferSource buffers, Vector3f sun) {
        var entity = Asteroids.client.get(key);
        if (live == null || entity == null || entity.level() != Minecraft.getInstance().level) return false;
        var r = entity.rock();
        if (origin.distanceToSqr(r.x()+.5, r.y()+.5, r.z()+.5) > Math.pow(entity.extent()+100, 2)) return false;
        return live.draw(entity, pose, buffers, origin, true, sun);
    }

    private boolean draw(AsteroidEntity entity, PoseStack pose, MultiBufferSource buffers, Vec3 eye, boolean cabin, Vector3f sun) {
        AsteroidShape shape = entity.shape();
        if (shape == null) return false;
        var mc = Minecraft.getInstance();
        maintain(mc.level, System.nanoTime());
        Cache cache = meshes.get(entity.getUUID());
        if (cache == null || cache.shape != shape) {
            if (cache != null) release(cache);
            cache = new Cache(shape);
            meshes.put(entity.getUUID(), cache);
            if (meshes.size() > MAX_ROCKS) removeFirst();
        }
        cache.lastUse = System.nanoTime();
        if (cache.mesh == null) {
            if (cache.job == null) {
                int extent = entity.extent();
                if (extent < 1 || extent > BeltField.REACH) return false;
                cache.job = submit(() -> AsteroidMesh.bake(shape, extent));
            } else if (cache.job.isDone()) {
                cache.mesh = completed(cache.job);
                cache.job = null;
            }
            if (cache.mesh == null) return false;
        }

        refreshSprites(mc);
        sunlight(sun);
        List<AsteroidMesh.Section> visible = prepare(cache, eye, cabin);
        var rock = shape.rock();
        pose.pushPose();
        // A tracked entity may live in a loaded chunk away from the physical center.
        Vec3 delta = new Vec3(rock.x()+.5, rock.y()+.5, rock.z()+.5).subtract(cabin ? eye : entity.position());
        if (cabin) {
            // Keep nearby walls at 1:1 scale. Compress only bodies beyond the ship window.
            float k = WindowDepth.scale(delta.length(), rock.range());
            pose.scale(k, k, k);
        }
        pose.translate(delta.x, delta.y, delta.z);
        var out = buffers.getBuffer(RenderType.entitySolid(TextureAtlas.LOCATION_BLOCKS));
        var transform = pose.last();
        for (var section : visible) {
            if (section.active.empty()) continue;
            float x = section.x * AsteroidMesh.SIDE - .5f;
            float y = section.y * AsteroidMesh.SIDE - .5f;
            float z = section.z * AsteroidMesh.SIDE - .5f;
            emit(out, transform, section, x, y, z, section.active.step(), section.active.faces());
            for (var side : AsteroidMesh.SIDES) {
                var border = section.border(side);
                emit(out, transform, section, x, y, z, border.step(), border.faces());
            }
        }
        pose.popPose();
        return true;
    }

    private List<AsteroidMesh.Section> prepare(Cache cache, Vec3 eye, boolean cabin) {
        var visible = new ArrayList<AsteroidMesh.Section>();
        var requests = new ArrayList<Request>();
        // A single large body can touch thousands of medium-distance sections. Once full,
        // admit only a closer replacement so a stationary camera stops scheduling work.
        double cutoff = detail.size() < MAX_DETAIL_SECTIONS ? Double.POSITIVE_INFINITY : 0;
        if (cutoff == 0) for (var resident : detail.keySet())
            cutoff = Math.max(cutoff, resident.distanceSquared(eye.x, eye.y, eye.z));
        for (var section : cache.mesh.sections) {
            Object revision = cache.shape.sectionRevision(section.x, section.y, section.z);
            double distance = section.distanceSquared(eye.x, eye.y, eye.z);
            int step = distance < FINE_RANGE_SQUARED ? 1 : distance < MEDIUM_RANGE_SQUARED ? 4 : 8;
            step = Math.min(step, section.baseStep);
            if (section.job != null && section.job.isDone()) {
                AsteroidMesh.Grid grid = completed(section.job);
                section.job = null;
                if (grid != null && grid.sectionRevision() == revision) {
                    if (grid.step() == section.baseStep) section.base = grid;
                    else {
                        section.detail = grid;
                        detail.put(section, Boolean.TRUE);
                    }
                }
            }

            boolean onScreen = cabin || frustum == null || frustum.isVisible(section.worldBounds);
            if (onScreen) visible.add(section);
            boolean baseCurrent = section.base.sectionRevision() == revision;
            boolean detailCurrent = section.detail != null && section.detail.sectionRevision() == revision;
            boolean useDetail = section.detail != null && (step < section.baseStep || !baseCurrent);
            activate(section, useDetail ? section.detail : section.base);
            if (useDetail && onScreen) detail.get(section);

            // The surrounding sections prefetch before a camera turn. Changes under the camera win the queue.
            if (!onScreen && distance > 24 * 24) continue;
            if (section.job != null && section.jobRevision != revision) {
                cancel(section.job);
                section.job = null;
            }
            boolean upToDate = step == section.baseStep ? baseCurrent : detailCurrent && section.detail.step() <= step;
            if (!upToDate && section.job == null) {
                if (step < section.baseStep && section.detail == null && distance >= cutoff) {
                    // Still apply edits to the coarse mesh outside the detailed budget.
                    if (baseCurrent) continue;
                    step = section.baseStep;
                }
                double priority = revision != null && !baseCurrent && !detailCurrent ? distance - 32768 : distance;
                requests.add(new Request(section, step, revision, priority));
            }
        }
        requests.sort(Comparator.comparingDouble(Request::priority));
        for (int i = 0; i < Math.min(requests.size(), 4); i++) {
            var request = requests.get(i);
            var section = request.section();
            int step = request.step();
            section.job = submit(() -> AsteroidMesh.Grid.bake(cache.shape, section, step));
            if (section.job == null) break;
            section.jobRevision = request.revision();
        }
        trimDetail(eye);
        return visible;
    }

    // The incoming light is in exterior coordinates. The ship pose rotates
    // both the geometry and sky later, so no inverse camera rotation belongs here.
    private void sunlight(Vector3f sun) {
        boolean shaderpack = ShaderpackBridge.isActive();
        if (lastShaderpack == shaderpack && lastSun.equals(sun)) return;
        lastShaderpack = shaderpack;
        lastSun.set(sun);
        for (int mask = 0; mask < 64; mask++) {
            float open = Integer.bitCount(mask) * .2f;
            float visibility = 0;
            for (var side : AsteroidMesh.SIDES) {
                if ((mask & (1 << side.ordinal())) == 0) continue;
                float d = Math.max(0, sun.dot(side.getStepX(), side.getStepY(), side.getStepZ()));
                visibility += d * d;
            }
            for (var side : AsteroidMesh.SIDES) {
                float cosine = Math.max(0, sun.dot(side.getStepX(), side.getStepY(), side.getStepZ()));
                float direct = (float)Math.sqrt(cosine * Math.min(1, visibility));
                int key = side.ordinal() * 64 + mask;
                // The belt has no vanilla skylight. Preserve a dim diffuse floor
                // while reducing both the lightmap and vertex colour in cavities.
                float diffuse = Math.min(1, open);
                brightness[key] = Math.round(118 + 53 * diffuse + 84 * direct);
                // Vanilla entity shading applies an extra directional multiplier.
                // Raise only open, sunlit faces. Leave the shader pack's exposure intact.
                float sunlight = direct * (shaderpack ? 4 : 4 + 3 * diffuse);
                lightmap[key] = LightTexture.pack(Math.round(3 + 4 * diffuse + sunlight),
                        Math.round(1 + 9 * diffuse + 5 * direct));
            }
        }
    }

    private void emit(VertexConsumer out, PoseStack.Pose pose, AsteroidMesh.Section section,
                      float ox, float oy, float oz, int step, int[] faces) {
        if (faces.length == 0) return;
        var masks = section.lighting(step, faces);
        for (int f = 0; f < faces.length; f++) {
            int packed = faces[f];
            float x = ox + (packed & 15), y = oy + (packed >> 4 & 15), z = oz + (packed >> 8 & 15);
            int orientation = packed >> 12 & 7;
            var side = AsteroidMesh.SIDES[orientation];
            var sprite = sprites[packed >> 15];
            int key = orientation * 64 + (masks[f] & 63);
            int near = masks[f] >> 6;
            int[] corners = CORNERS[orientation];
            for (int i = 0; i < corners.length; i++) {
                int corner = corners[i];
                vertices.write(out, pose, x + (corner & 1) * step, y + (corner >> 1 & 1) * step,
                        z + (corner >> 2 & 1) * step, i < 2 ? sprite.getU0() : sprite.getU1(),
                        i == 0 || i == 3 ? sprite.getV1() : sprite.getV0(), lightmap[key],
                        side.getStepX(), side.getStepY(), side.getStepZ(),
                        brightness[key] * (8 - Integer.bitCount(near & OCCLUDERS[corner])) >> 3);
            }
        }
    }

    private void refreshSprites(Minecraft mc) {
        Object epoch = mc.getModelManager().getMissingModel();
        if (atlasEpoch == epoch) return;
        atlasEpoch = epoch;
        for (int i = 0; i < MATERIALS.length; i++) {
            var state = ExpeditionPlatform.block(MATERIALS[i]).defaultBlockState();
            sprites[i + 1] = mc.getBlockRenderer().getBlockModel(state).getParticleIcon();
        }
    }

    /** Expire CPU-only meshes and abandon jobs when the client changes worlds. */
    public static void tick() {
        if (live != null) live.maintain(Minecraft.getInstance().level, System.nanoTime());
    }

    private void maintain(ClientLevel level, long now) {
        if (this.level != level) {
            clear();
            this.level = level;
        }
        if (now - nextSweep < 0) return;
        nextSweep = now + TimeUnit.SECONDS.toNanos(1);
        var iterator = meshes.values().iterator();
        while (iterator.hasNext()) {
            Cache cache = iterator.next();
            if (now - cache.lastUse < EXPIRY) break;
            release(cache);
            iterator.remove();
        }
    }

    private void trimDetail(Vec3 eye) {
        while (detail.size() > MAX_DETAIL_SECTIONS) {
            AsteroidMesh.Section section = null;
            double farthest = -1;
            for (var resident : detail.keySet()) {
                double distance = resident.distanceSquared(eye.x, eye.y, eye.z);
                if (distance > farthest) {
                    section = resident;
                    farthest = distance;
                }
            }
            if (section == null) break;
            detail.remove(section);
            section.detail = null;
            activate(section, section.base);
        }
    }

    private static void activate(AsteroidMesh.Section section, AsteroidMesh.Grid grid) {
        if (section.active == grid) return;
        section.active = grid;
        section.invalidateLighting();
        Arrays.fill(section.borders, null);
        for (var face : AsteroidMesh.SIDES) {
            var neighbor = section.neighbors[face.ordinal()];
            if (neighbor != null) neighbor.borders[face.getOpposite().ordinal()] = null;
        }
    }

    private void clear() {
        meshes.values().forEach(this::release);
        meshes.clear();
        detail.clear();
        level = null;
    }

    private void removeFirst() {
        Iterator<Cache> iterator = meshes.values().iterator();
        release(iterator.next());
        iterator.remove();
    }

    private void release(Cache cache) {
        cancel(cache.job);
        if (cache.mesh == null) return;
        for (var section : cache.mesh.sections) {
            cancel(section.job);
            detail.remove(section);
        }
    }

    private static <T> Future<T> submit(Supplier<T> task) {
        try {
            return BAKERS.submit(task::get);
        } catch (RejectedExecutionException full) {
            return null;
        }
    }

    private static void cancel(Future<?> future) {
        if (future == null) return;
        future.cancel(true);
        if (future instanceof Runnable queued) BAKERS.remove(queued);
    }

    private static <T> T completed(Future<T> future) {
        try {
            return future.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException failure) {
            LogUtils.getLogger().error("Could not bake asteroid geometry", failure.getCause());
        }
        return null;
    }

    private record Request(AsteroidMesh.Section section, int step, Object revision, double priority) {}

    private static final class Cache {
        final AsteroidShape shape;
        Future<AsteroidMesh> job;
        AsteroidMesh mesh;
        long lastUse;

        Cache(AsteroidShape shape) {
            this.shape = shape;
        }
    }
}
