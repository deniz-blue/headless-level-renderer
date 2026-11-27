package lt.tsx.headlessmc.render;

import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

public final class SectionMeshes implements AutoCloseable {
    public static final int DISTANCE_IN_CHUNKS = 6;
    public static final float FIELD_OF_VIEW = 70.0F;
    private static final float NEAR_PLANE = 0.05F;

    private static final int MESHING_THREADS = Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
    private static final ExecutorService MESHING = Executors.newFixedThreadPool(
        MESHING_THREADS, Thread.ofPlatform().name("Picture meshing ", 1).daemon().factory()
    );

    final Camera camera;
    final int width;
    final int height;
    final LevelLighting lighting;
    final LevelSky sky;
    final List<Section> sections = new ArrayList<>();
    private final List<SectionBufferBuilderPack> buffers = new ArrayList<>();

    record Section(SectionPos pos, SectionCompiler.Results results) {
    }

    private record MeshedShare(SectionBufferBuilderPack buffers, List<Section> sections) {
        private void close() {
            sections.forEach(section -> section.results().release());
            buffers.close();
        }
    }

    private SectionMeshes(Camera camera, int width, int height, LevelLighting lighting, LevelSky sky) {
        this.camera = camera;
        this.width = width;
        this.height = height;
        this.lighting = lighting;
        this.sky = sky;
    }

    public static CompletableFuture<SectionMeshes> compile(
        BlockAndTintGetter level, LevelLighting lighting, LevelSky sky, Camera camera, int width, int height
    ) {
        List<SectionPos> visible = visibleSections(level, camera, width, height);
        List<CompletableFuture<MeshedShare>> shares = new ArrayList<>();
        for (int first = 0; first < MESHING_THREADS; first++) {
            int start = first;
            shares.add(CompletableFuture.supplyAsync(() -> compileShare(level, camera, visible, start), MESHING));
        }
        return CompletableFuture.allOf(shares.toArray(CompletableFuture[]::new)).handle((ignored, failure) -> {
            List<MeshedShare> done = shares.stream().filter(share -> !share.isCompletedExceptionally()).map(CompletableFuture::join).toList();
            if (failure != null) {
                done.forEach(MeshedShare::close);
                throw failure instanceof CompletionException wrapped ? wrapped : new CompletionException(failure);
            }
            SectionMeshes meshes = new SectionMeshes(camera, width, height, lighting, sky);
            for (MeshedShare share : done) {
                meshes.buffers.add(share.buffers());
                meshes.sections.addAll(share.sections());
            }
            return meshes;
        });
    }

    private static List<SectionPos> visibleSections(BlockAndTintGetter level, Camera camera, int width, int height) {
        Frustum frustum = new Frustum(modelView(camera), projection(width, height));
        frustum.prepare(camera.x(), camera.y(), camera.z());
        SectionPos center = SectionPos.of(BlockPos.containing(camera.x(), camera.y(), camera.z()));
        List<SectionPos> visible = new ArrayList<>();
        for (int x = center.x() - DISTANCE_IN_CHUNKS; x <= center.x() + DISTANCE_IN_CHUNKS; x++) {
            for (int z = center.z() - DISTANCE_IN_CHUNKS; z <= center.z() + DISTANCE_IN_CHUNKS; z++) {
                for (int y = level.getMinSection(); y < level.getMaxSection(); y++) {
                    BlockPos origin = SectionPos.of(x, y, z).origin();
                    if (frustum.isVisible(new AABB(origin.getX(), origin.getY(), origin.getZ(), origin.getX() + 16, origin.getY() + 16, origin.getZ() + 16))) {
                        visible.add(SectionPos.of(x, y, z));
                    }
                }
            }
        }
        return visible;
    }

    private static MeshedShare compileShare(BlockAndTintGetter level, Camera camera, List<SectionPos> visible, int first) {
        Minecraft minecraft = Minecraft.getInstance();
        SectionCompiler compiler = new SectionCompiler(minecraft.getBlockRenderer(), minecraft.getBlockEntityRenderDispatcher());
        LevelSectionRegion region = new LevelSectionRegion(level);
        MeshedShare share = new MeshedShare(new SectionBufferBuilderPack(), new ArrayList<>());
        try {
            for (int i = first; i < visible.size(); i += MESHING_THREADS) {
                SectionPos section = visible.get(i);
                SectionCompiler.Results results = compiler.compile(section, region, sortingFrom(camera, section.origin()), share.buffers());
                if (results.renderedLayers.isEmpty()) results.release();
                else share.sections().add(new Section(section, results));
            }
            return share;
        } catch (Throwable e) {
            share.close();
            throw e;
        }
    }

    static Matrix4f projection(int width, int height) {
        return new Matrix4f().perspective((float) Math.toRadians(FIELD_OF_VIEW), (float) width / height, NEAR_PLANE, DISTANCE_IN_CHUNKS * 16.0F * 4.0F);
    }

    static Matrix4f modelView(Camera camera) {
        Quaternionf rotation = new Quaternionf().rotationYXZ((float) Math.PI - (float) Math.toRadians(camera.yaw()), (float) -Math.toRadians(camera.pitch()), 0.0F);
        return new Matrix4f().rotation(rotation.conjugate());
    }

    private static VertexSorting sortingFrom(Camera camera, BlockPos origin) {
        return VertexSorting.byDistance((float) (camera.x() - origin.getX()), (float) (camera.y() - origin.getY()), (float) (camera.z() - origin.getZ()));
    }

    @Override
    public void close() {
        sections.forEach(section -> section.results().release());
        buffers.forEach(SectionBufferBuilderPack::close);
    }
}
