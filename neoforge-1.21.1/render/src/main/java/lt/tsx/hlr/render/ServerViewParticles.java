package lt.tsx.hlr.render;

import lt.tsx.hlr.api.CameraPose;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

public final class ServerViewParticles implements ViewParticles {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ThreadLocal<List<SpawnedParticle>> RECORDING = new ThreadLocal<>();
    private static final Set<Block> FAILING_BLOCKS = ConcurrentHashMap.newKeySet();
    private static final int SAMPLES_PER_TICK = 667;
    private static final int NEAR_SAMPLE_REACH = 16;
    private static final int FAR_SAMPLE_REACH = 32;
    private static final int TICKS_BEFORE_FIRST_FRAME = 100;
    private static final int MAX_PARTICLES = 8192;
    private static final double MAXIMUM_COLLISION_VELOCITY_SQUARED = Mth.square(100.0);

    private final RandomSource random = new SingleThreadedRandomSource(RandomSupport.generateUniqueSeed());
    private final Long2ObjectOpenHashMap<LevelChunk> chunksAnimatedThisTick = new Long2ObjectOpenHashMap<>();
    private final List<SimulatedParticle> particles = new ArrayList<>();
    private volatile List<ParticleQuad> quads = List.of();
    private int ticksOwed = TICKS_BEFORE_FIRST_FRAME;
    private boolean warm;

    public static void recordIfActive(ParticleOptions options, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed) {
        List<SpawnedParticle> recording = RECORDING.get();
        if (recording != null) recording.add(new SpawnedParticle(options.getType(), x, y, z, xSpeed, ySpeed, zSpeed));
    }

    boolean tickFor(long nanos, ViewColumns columns, CameraPose camera, int distanceInChunks) {
        Level level = columns.level();
        if (Minecraft.getInstance().particleEngine == null) return true;
        long start = System.nanoTime();
        BlockPos eye = BlockPos.containing(camera.x(), camera.y(), camera.z());
        chunksAnimatedThisTick.clear();
        List<BlockEntity> litCampfires = litCampfiresAround(columns, eye, distanceInChunks);
        do {
            step(level, litCampfires, eye);
            ticksOwed--;
        } while (ticksOwed > 0 && System.nanoTime() - start < nanos);
        chunksAnimatedThisTick.clear();
        if (ticksOwed > 0) return false;
        ticksOwed = 1;
        warm = true;
        List<ParticleQuad> next = new ArrayList<>(particles.size());
        for (SimulatedParticle particle : particles) next.add(particle.quad(level));
        quads = next;
        return true;
    }

    boolean isWarm() {
        return warm;
    }

    @Override
    public void draw(LightTexture lightmap, PosedMinecraftCamera camera, Frustum frustum, Predicate<ParticleRenderType> types) {
        List<ParticleQuad> quads = this.quads;
        if (quads.isEmpty()) return;
        Vec3 eye = camera.getPosition();
        Quaternionf facing = camera.rotation();
        lightmap.turnOnLightLayer();
        RenderSystem.enableDepthTest();
        for (ParticleRenderType type : List.of(ParticleRenderType.PARTICLE_SHEET_OPAQUE, ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT)) {
            if (!types.test(type)) continue;
            RenderSystem.setShader(GameRenderer::getParticleShader);
            BufferBuilder builder = type.begin(Tesselator.getInstance(), Minecraft.getInstance().getTextureManager());
            for (ParticleQuad quad : quads) {
                if (quad.translucent() == (type == ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT) && frustum.isVisible(quad.bounds())) quad.addTo(builder, eye, facing);
            }
            MeshData mesh = builder.build();
            if (mesh != null) BufferUploader.drawWithShader(mesh);
        }
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        lightmap.turnOffLightLayer();
    }

    private void step(Level level, List<BlockEntity> litCampfires, BlockPos eye) {
        particles.removeIf(particle -> !particle.tick(level, random));
        List<SpawnedParticle> spawned = new ArrayList<>();
        RECORDING.set(spawned);
        try {
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int i = 0; i < SAMPLES_PER_TICK; i++) {
                animateRandomBlock(level, eye, NEAR_SAMPLE_REACH, pos);
                animateRandomBlock(level, eye, FAR_SAMPLE_REACH, pos);
            }
        } finally {
            RECORDING.remove();
        }
        smokeFromCampfires(litCampfires, spawned);
        for (SpawnedParticle spawn : spawned) {
            if (particles.size() >= MAX_PARTICLES) break;
            SimulatedParticle particle = SimulatedParticle.of(spawn, random);
            if (particle != null) particles.add(particle);
        }
    }

    private void animateRandomBlock(Level level, BlockPos eye, int reach, BlockPos.MutableBlockPos pos) {
        pos.set(
            eye.getX() + random.nextInt(reach) - random.nextInt(reach),
            eye.getY() + random.nextInt(reach) - random.nextInt(reach),
            eye.getZ() + random.nextInt(reach) - random.nextInt(reach)
        );
        BlockState state = blockStateAt(level, pos);
        Block block = state.getBlock();
        if (FAILING_BLOCKS.contains(block)) return;
        try {
            block.animateTick(state, level, pos, random);
        } catch (RuntimeException | LinkageError | AssertionError | StackOverflowError e) {
            FAILING_BLOCKS.add(block);
            LOGGER.error("Animating {} at {} failed; server views skip its particles from now on", BuiltInRegistries.BLOCK.getKey(block), pos.immutable(), e);
        }
    }

    private BlockState blockStateAt(Level level, BlockPos pos) {
        if (level.isOutsideBuildHeight(pos)) return Blocks.VOID_AIR.defaultBlockState();
        int chunkX = pos.getX() >> 4;
        int chunkZ = pos.getZ() >> 4;
        LevelChunk chunk = chunksAnimatedThisTick.computeIfAbsent(ChunkPos.asLong(chunkX, chunkZ), key -> level.getChunk(chunkX, chunkZ));
        return chunk.getBlockState(pos);
    }

    private static List<BlockEntity> litCampfiresAround(ViewColumns columns, BlockPos eye, int distanceInChunks) {
        List<BlockEntity> campfires = new ArrayList<>();
        int centreX = eye.getX() >> 4;
        int centreZ = eye.getZ() >> 4;
        for (int chunkX = centreX - distanceInChunks; chunkX <= centreX + distanceInChunks; chunkX++) {
            for (int chunkZ = centreZ - distanceInChunks; chunkZ <= centreZ + distanceInChunks; chunkZ++) {
                LevelChunk chunk = columns.chunk(chunkX, chunkZ);
                if (chunk == null) continue;
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    if (blockEntity instanceof CampfireBlockEntity && blockEntity.getBlockState().getValue(CampfireBlock.LIT)) campfires.add(blockEntity);
                }
            }
        }
        return campfires;
    }

    // CampfireBlockEntity.particleTick, which only a client ticks, with this view's random in place of the level's.
    private void smokeFromCampfires(List<BlockEntity> litCampfires, List<SpawnedParticle> spawned) {
        for (BlockEntity blockEntity : litCampfires) {
            if (random.nextFloat() >= 0.11F) continue;
            BlockState state = blockEntity.getBlockState();
            ParticleType<?> type = state.getValue(CampfireBlock.SIGNAL_FIRE) ? ParticleTypes.CAMPFIRE_SIGNAL_SMOKE : ParticleTypes.CAMPFIRE_COSY_SMOKE;
            BlockPos pos = blockEntity.getBlockPos();
            int puffs = random.nextInt(2) + 2;
            for (int i = 0; i < puffs; i++) {
                spawned.add(new SpawnedParticle(
                    type,
                    pos.getX() + 0.5 + random.nextDouble() / 3.0 * (random.nextBoolean() ? 1 : -1),
                    pos.getY() + random.nextDouble() + random.nextDouble(),
                    pos.getZ() + 0.5 + random.nextDouble() / 3.0 * (random.nextBoolean() ? 1 : -1),
                    0.0, 0.07, 0.0
                ));
            }
        }
    }

    private record SpawnedParticle(ParticleType<?> type, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed) {
    }

    private record ParticleQuad(double x, double y, double z, float size, TextureAtlasSprite sprite, float grey, float alpha, int light, boolean translucent) {
        AABB bounds() {
            return new AABB(x - size, y - size, z - size, x + size, y + size, z + size);
        }

        void addTo(BufferBuilder builder, Vec3 eye, Quaternionf facing) {
            float x = (float) (this.x - eye.x);
            float y = (float) (this.y - eye.y);
            float z = (float) (this.z - eye.z);
            addVertex(builder, facing, x, y, z, 1.0F, -1.0F, sprite.getU1(), sprite.getV1());
            addVertex(builder, facing, x, y, z, 1.0F, 1.0F, sprite.getU1(), sprite.getV0());
            addVertex(builder, facing, x, y, z, -1.0F, 1.0F, sprite.getU0(), sprite.getV0());
            addVertex(builder, facing, x, y, z, -1.0F, -1.0F, sprite.getU0(), sprite.getV1());
        }

        private void addVertex(BufferBuilder builder, Quaternionf facing, float x, float y, float z, float corner, float cornerUp, float u, float v) {
            Vector3f vertex = new Vector3f(corner, cornerUp, 0.0F).rotate(facing).mul(size).add(x, y, z);
            builder.addVertex(vertex.x(), vertex.y(), vertex.z()).setUv(u, v).setColor(grey, grey, grey, alpha).setLight(light);
        }
    }

    // FlameParticle, SmokeParticle (BaseAshSmokeParticle) and CampfireSmokeParticle, with Particle's movement and collision.
    private static final class SimulatedParticle {
        private enum Kind { FLAME, SMOKE, CAMPFIRE_SMOKE }

        private final Kind kind;
        private final SpriteSet sprites;
        private TextureAtlasSprite sprite;
        private double x;
        private double y;
        private double z;
        private double xd;
        private double yd;
        private double zd;
        private AABB box;
        private int age;
        private int lifetime;
        private float quadSize;
        private float friction = 0.98F;
        private float gravity;
        private float grey = 1.0F;
        private float alpha = 1.0F;
        private boolean stoppedByCollision;
        private boolean onGround;

        private SimulatedParticle(Kind kind, SpriteSet sprites, double x, double y, double z, float size, RandomSource random) {
            this.kind = kind;
            this.sprites = sprites;
            this.x = x;
            this.y = y;
            this.z = z;
            this.box = new AABB(x - size / 2.0, y, z - size / 2.0, x + size / 2.0, y + size, z + size / 2.0);
            this.quadSize = 0.1F * (random.nextFloat() * 0.5F + 0.5F) * 2.0F;
        }

        static SimulatedParticle of(SpawnedParticle spawn, RandomSource random) {
            ParticleType<?> type = spawn.type();
            Kind kind;
            if (type == ParticleTypes.FLAME || type == ParticleTypes.SOUL_FIRE_FLAME || type == ParticleTypes.SMALL_FLAME) kind = Kind.FLAME;
            else if (type == ParticleTypes.SMOKE) kind = Kind.SMOKE;
            else if (type == ParticleTypes.CAMPFIRE_COSY_SMOKE || type == ParticleTypes.CAMPFIRE_SIGNAL_SMOKE) kind = Kind.CAMPFIRE_SMOKE;
            else return null;
            SpriteSet spriteSet = Minecraft.getInstance().particleEngine.spriteSets.get(BuiltInRegistries.PARTICLE_TYPE.getKey(type));
            if (spriteSet == null) return null;
            boolean small = type == ParticleTypes.SMALL_FLAME;
            SimulatedParticle particle = new SimulatedParticle(kind, spriteSet, spawn.x(), spawn.y(), spawn.z(), kind == Kind.CAMPFIRE_SMOKE ? 0.25F : small ? 0.1F : 0.2F, random);
            switch (kind) {
                case FLAME -> {
                    particle.randomVelocity(spawn, random);
                    particle.friction = 0.96F;
                    particle.xd = particle.xd * 0.01F + spawn.xSpeed();
                    particle.yd = particle.yd * 0.01F + spawn.ySpeed();
                    particle.zd = particle.zd * 0.01F + spawn.zSpeed();
                    particle.x += (random.nextFloat() - random.nextFloat()) * 0.05F;
                    particle.y += (random.nextFloat() - random.nextFloat()) * 0.05F;
                    particle.z += (random.nextFloat() - random.nextFloat()) * 0.05F;
                    particle.lifetime = (int) (8.0 / (random.nextDouble() * 0.8 + 0.2)) + 4;
                    particle.sprite = spriteSet.get(random);
                    if (small) particle.quadSize *= 0.5F;
                }
                case SMOKE -> {
                    particle.randomVelocity(new SpawnedParticle(type, spawn.x(), spawn.y(), spawn.z(), 0.0, 0.0, 0.0), random);
                    particle.friction = 0.96F;
                    particle.gravity = -0.1F;
                    particle.xd = particle.xd * 0.1F + spawn.xSpeed();
                    particle.yd = particle.yd * 0.1F + spawn.ySpeed();
                    particle.zd = particle.zd * 0.1F + spawn.zSpeed();
                    particle.grey = random.nextFloat() * 0.3F;
                    particle.quadSize *= 0.75F;
                    particle.lifetime = Math.max((int) (8 / (random.nextFloat() * 0.8 + 0.2)), 1);
                    particle.sprite = spriteSet.get(particle.age, particle.lifetime);
                }
                case CAMPFIRE_SMOKE -> {
                    particle.quadSize *= 3.0F;
                    boolean signal = type == ParticleTypes.CAMPFIRE_SIGNAL_SMOKE;
                    particle.lifetime = random.nextInt(50) + (signal ? 280 : 80);
                    particle.gravity = 3.0E-6F;
                    particle.xd = spawn.xSpeed();
                    particle.yd = spawn.ySpeed() + random.nextFloat() / 500.0F;
                    particle.zd = spawn.zSpeed();
                    particle.alpha = signal ? 0.95F : 0.9F;
                    particle.sprite = spriteSet.get(random);
                }
            }
            return particle;
        }

        private void randomVelocity(SpawnedParticle spawn, RandomSource random) {
            xd = spawn.xSpeed() + (random.nextDouble() * 2.0 - 1.0) * 0.4F;
            yd = spawn.ySpeed() + (random.nextDouble() * 2.0 - 1.0) * 0.4F;
            zd = spawn.zSpeed() + (random.nextDouble() * 2.0 - 1.0) * 0.4F;
            double speed = (random.nextDouble() + random.nextDouble() + 1.0) * 0.15F;
            double length = Math.sqrt(xd * xd + yd * yd + zd * zd);
            xd = xd / length * speed * 0.4F;
            yd = yd / length * speed * 0.4F + 0.1F;
            zd = zd / length * speed * 0.4F;
        }

        boolean tick(Level level, RandomSource random) {
            if (kind == Kind.CAMPFIRE_SMOKE) {
                if (age++ >= lifetime || alpha <= 0.0F) return false;
                xd += random.nextFloat() / 5000.0F * (random.nextBoolean() ? 1 : -1);
                zd += random.nextFloat() / 5000.0F * (random.nextBoolean() ? 1 : -1);
                yd -= gravity;
                move(level, xd, yd, zd);
                if (age >= lifetime - 60 && alpha > 0.01F) alpha -= 0.015F;
                return true;
            }
            if (age++ >= lifetime) return false;
            double yBefore = y;
            yd -= 0.04 * gravity;
            move(level, xd, yd, zd);
            if (kind == Kind.SMOKE && y == yBefore) {
                xd *= 1.1;
                zd *= 1.1;
            }
            xd *= friction;
            yd *= friction;
            zd *= friction;
            if (onGround) {
                xd *= 0.7F;
                zd *= 0.7F;
            }
            if (kind == Kind.SMOKE) sprite = sprites.get(age, lifetime);
            return true;
        }

        private void move(Level level, double dx, double dy, double dz) {
            if (kind == Kind.FLAME) {
                moveBox(dx, dy, dz);
                return;
            }
            if (stoppedByCollision) return;
            double wantedX = dx;
            double wantedY = dy;
            double wantedZ = dz;
            if ((dx != 0.0 || dy != 0.0 || dz != 0.0) && dx * dx + dy * dy + dz * dz < MAXIMUM_COLLISION_VELOCITY_SQUARED) {
                Vec3 allowed = Entity.collideBoundingBox(null, new Vec3(dx, dy, dz), box, level, List.of());
                dx = allowed.x;
                dy = allowed.y;
                dz = allowed.z;
            }
            if (dx != 0.0 || dy != 0.0 || dz != 0.0) moveBox(dx, dy, dz);
            if (Math.abs(wantedY) >= 1.0E-5F && Math.abs(dy) < 1.0E-5F) stoppedByCollision = true;
            onGround = wantedY != dy && wantedY < 0.0;
            if (wantedX != dx) xd = 0.0;
            if (wantedZ != dz) zd = 0.0;
        }

        private void moveBox(double dx, double dy, double dz) {
            box = box.move(dx, dy, dz);
            x = (box.minX + box.maxX) / 2.0;
            y = box.minY;
            z = (box.minZ + box.maxZ) / 2.0;
        }

        ParticleQuad quad(Level level) {
            float progress = (float) age / lifetime;
            float size = switch (kind) {
                case FLAME -> quadSize * (1.0F - progress * progress * 0.5F);
                case SMOKE -> quadSize * Mth.clamp(progress * 32.0F, 0.0F, 1.0F);
                case CAMPFIRE_SMOKE -> quadSize;
            };
            BlockPos pos = BlockPos.containing(x, y, z);
            int light = LevelRenderer.getLightColor(level, pos);
            if (kind == Kind.FLAME) {
                int blockLight = Math.min((light & 0xFF) + (int) (Mth.clamp(progress, 0.0F, 1.0F) * 15.0F * 16.0F), 240);
                light = blockLight | (light >> 16 & 0xFF) << 16;
            }
            return new ParticleQuad(x, y, z, size, sprite, grey, alpha, light, kind == Kind.CAMPFIRE_SMOKE);
        }
    }
}
