package lt.tsx.hlr.render;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import org.jetbrains.annotations.Nullable;

final class ServerViewClientLevel extends ClientLevel {
    private static final InstanceFields LEVEL_FIELDS = InstanceFields.declaredBy(AttachmentHolder.class, Level.class);

    private ServerLevel viewed;

    // ClientLevel's constructor needs a connection and a level renderer, which a server does not have.
    private ServerViewClientLevel() {
        super(null, null, null, null, 0, 0, null, null, false, 0L);
    }

    static ServerViewClientLevel of(ServerLevel viewed) {
        ServerViewClientLevel level = UnsafeAllocation.withoutConstructor(ServerViewClientLevel.class);
        LEVEL_FIELDS.copy(viewed, level);
        level.viewed = viewed;
        ClientLevelData data = new ClientLevelData(viewed.getDifficulty(), viewed.getLevelData().isHardcore(), viewed.isFlat());
        data.setGameTime(viewed.getGameTime());
        data.setDayTime(viewed.getDayTime());
        level.levelData = data;
        level.clientLevelData = data;
        level.isClientSide = true;
        level.effects = DimensionSpecialEffects.forType(viewed.dimensionType());
        level.players = List.of();
        return level;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return viewed.getBlockState(pos);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return viewed.getFluidState(pos);
    }

    @Override
    public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
        return viewed.getBlockEntity(pos);
    }

    @Override
    public ChunkAccess getChunk(int chunkX, int chunkZ, ChunkStatus status, boolean required) {
        return viewed.getChunk(chunkX, chunkZ, status, required);
    }

    @Override
    public int getHeight(Heightmap.Types type, int x, int z) {
        return viewed.getHeight(type, x, z);
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return viewed.getLightEngine();
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        return viewed.getBrightness(layer, pos);
    }

    @Override
    public int getRawBrightness(BlockPos pos, int darkening) {
        return viewed.getRawBrightness(pos, darkening);
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        return resolver.getColor(viewed.getBiome(pos).value(), pos.getX(), pos.getZ());
    }

    @Override
    public @Nullable MapItemSavedData getMapData(MapId id) {
        return viewed.getMapData(id);
    }

    @Override
    public RecipeManager getRecipeManager() {
        return viewed.getRecipeManager();
    }

    @Override
    public Scoreboard getScoreboard() {
        return viewed.getScoreboard();
    }

    @Override
    public TickRateManager tickRateManager() {
        return viewed.tickRateManager();
    }

    @Override
    public @Nullable Entity getEntity(int id) {
        return viewed.getEntity(id);
    }

    @Override
    public List<Entity> getEntities(@Nullable Entity except, AABB area, Predicate<? super Entity> matching) {
        return viewed.getEntities(except, area, matching);
    }

    @Override
    public <T extends Entity> void getEntities(EntityTypeTest<Entity, T> type, AABB area, Predicate<? super T> matching, List<? super T> found, int limit) {
        viewed.getEntities(type, area, matching, found, limit);
    }

    @Override
    public void addParticle(ParticleOptions particle, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed) {
    }

    @Override
    public void addParticle(ParticleOptions particle, boolean overrideLimiter, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed) {
    }

    @Override
    public void addAlwaysVisibleParticle(ParticleOptions particle, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed) {
    }

    @Override
    public void addAlwaysVisibleParticle(ParticleOptions particle, boolean overrideLimiter, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed) {
    }

    @Override
    public void playLocalSound(Entity entity, SoundEvent sound, SoundSource source, float volume, float pitch) {
    }

    @Override
    public void playLocalSound(double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch, boolean distanceDelay) {
    }
}
