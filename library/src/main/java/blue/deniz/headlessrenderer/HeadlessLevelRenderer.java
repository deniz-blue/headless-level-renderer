package blue.deniz.headlessrenderer;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

public final class HeadlessLevelRenderer implements AutoCloseable {
    private static final float NEAR_PLANE = 0.05F;
    private static final float SKY_RED = 0.47F;
    private static final float SKY_GREEN = 0.65F;
    private static final float SKY_BLUE = 1.0F;
    private static final int KEPT_MESHES_PER_SECTION_IN_DISTANCE = 4;

    private final TextureTarget target;
    private final int distanceInChunks;
    private final SectionCompiler compiler;
    private final ExecutorService meshingThreads;
    private final List<SectionBufferBuilderPack> meshingBuffers = new ArrayList<>();
    private final BlockingQueue<SectionBufferBuilderPack> freeMeshingBuffers = new LinkedBlockingQueue<>();
    private final ByteBufferBuilder translucentQuadOrder = new ByteBufferBuilder(RenderType.translucent().bufferSize());
    private final Long2ObjectOpenHashMap<SectionMesh> meshes = new Long2ObjectOpenHashMap<>();
    private ChunkSectionsLevel level;
    private Vec3 position = Vec3.ZERO;
    private float yaw;
    private float pitch;
    private float fov = 70.0F;

    public HeadlessLevelRenderer(int width, int height, int distanceInChunks, int meshingThreadCount) {
        RenderSystem.assertOnRenderThread();
        Minecraft minecraft = Minecraft.getInstance();
        this.target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
        this.distanceInChunks = distanceInChunks;
        this.compiler = new SectionCompiler(minecraft.getBlockRenderer(), minecraft.getBlockEntityRenderDispatcher());
        this.meshingThreads = Executors.newFixedThreadPool(
            meshingThreadCount, Thread.ofPlatform().name("Headless level meshing ", 1).daemon().factory()
        );
        for (int i = 0; i < meshingThreadCount + 2; i++) meshingBuffers.add(new SectionBufferBuilderPack());
        freeMeshingBuffers.addAll(meshingBuffers);
    }

    public void resize(int width, int height) {
        if (width != target.width || height != target.height) target.resize(width, height, Minecraft.ON_OSX);
    }

    public void view(ChunkSectionsLevel level) {
        this.level = level;
    }

    public void camera(double x, double y, double z, float yaw, float pitch, float fov) {
        this.position = new Vec3(x, y, z);
        this.yaw = yaw;
        this.pitch = pitch;
        this.fov = fov;
    }

    public NativeImage render() {
        RenderSystem.assertOnRenderThread();
        Matrix4f projection = new Matrix4f().perspective(
            (float) Math.toRadians(fov), (float) target.width / target.height, NEAR_PLANE, distanceInChunks * 16.0F * 4.0F
        );
        Matrix4f modelView = new Matrix4f().rotation(cameraRotation().conjugate());
        List<SectionPos> visible = visibleSections(modelView, projection);
        meshChangedSections(visible);
        sortTranslucentQuads(visible);

        RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
        FogRenderer.setupNoFog();
        RenderSystem.enableCull();
        target.setClearColor(SKY_RED, SKY_GREEN, SKY_BLUE, 1.0F);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        for (RenderType layer : RenderType.chunkBufferLayers()) {
            List<SectionPos> order = new ArrayList<>(visible);
            Comparator<SectionPos> nearestFirst = Comparator.comparingDouble(section -> section.center().distToCenterSqr(position));
            order.sort(layer == RenderType.translucent() ? nearestFirst.reversed() : nearestFirst);
            drawLayer(layer, order, modelView, projection);
        }
        NativeImage image = Screenshot.takeScreenshot(target);
        target.unbindWrite();
        forgetFarMeshes();
        return image;
    }

    @Override
    public void close() {
        meshingThreads.shutdownNow();
        meshes.values().forEach(SectionMesh::close);
        meshes.clear();
        meshingBuffers.forEach(SectionBufferBuilderPack::close);
        translucentQuadOrder.close();
        target.destroyBuffers();
    }

    private Quaternionf cameraRotation() {
        return new Quaternionf().rotationYXZ((float) Math.PI - (float) Math.toRadians(yaw), (float) -Math.toRadians(pitch), 0.0F);
    }

    private List<SectionPos> visibleSections(Matrix4f modelView, Matrix4f projection) {
        Frustum frustum = new Frustum(modelView, projection);
        frustum.prepare(position.x, position.y, position.z);
        List<SectionPos> sections = new ArrayList<>();
        SectionPos center = SectionPos.of(BlockPos.containing(position));
        for (int x = center.x() - distanceInChunks; x <= center.x() + distanceInChunks; x++) {
            for (int z = center.z() - distanceInChunks; z <= center.z() + distanceInChunks; z++) {
                for (int y = level.getMinSection(); y < level.getMaxSection(); y++) {
                    SectionPos section = SectionPos.of(x, y, z);
                    BlockPos origin = section.origin();
                    if (frustum.isVisible(new AABB(origin.getX(), origin.getY(), origin.getZ(), origin.getX() + 16, origin.getY() + 16, origin.getZ() + 16))) {
                        sections.add(section);
                    }
                }
            }
        }
        return sections;
    }

    private void meshChangedSections(List<SectionPos> visible) {
        CompletionService<MeshedSection> meshed = new ExecutorCompletionService<>(meshingThreads);
        int meshing = 0;
        for (SectionPos section : visible) {
            PalettedContainer<BlockState>[] around = sectionsAround(section);
            SectionMesh current = meshes.get(section.asLong());
            if (current != null && current.builtFrom(around)) continue;
            if (current != null) meshes.remove(section.asLong()).close();
            if (around[13] == null) {
                meshes.put(section.asLong(), new SectionMesh(around, Map.of(), null));
                continue;
            }
            ChunkSectionsLevel meshedLevel = level;
            Vec3 camera = position;
            meshed.submit(() -> mesh(meshedLevel, section, around, camera));
            meshing++;
        }
        Throwable failure = null;
        for (; meshing > 0; meshing--) {
            try {
                MeshedSection result = meshed.take().get();
                try {
                    meshes.put(result.section().asLong(), result.upload());
                } catch (Throwable e) {
                    result.results().release();
                    failure = e;
                } finally {
                    freeMeshingBuffers.add(result.buffers());
                }
            } catch (ExecutionException e) {
                failure = e.getCause();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
        if (failure != null) throw new IllegalStateException("could not mesh the level", failure);
    }

    private MeshedSection mesh(ChunkSectionsLevel level, SectionPos section, PalettedContainer<BlockState>[] around, Vec3 camera)
        throws InterruptedException {
        SectionBufferBuilderPack buffers = freeMeshingBuffers.take();
        try {
            SectionCompiler.Results results = compiler.compile(section, new LevelSectionRegion(level, section), sortingFrom(camera, section), buffers);
            return new MeshedSection(section, around, camera, results, buffers);
        } catch (Throwable e) {
            freeMeshingBuffers.add(buffers);
            throw e;
        }
    }

    @SuppressWarnings("unchecked")
    private PalettedContainer<BlockState>[] sectionsAround(SectionPos section) {
        PalettedContainer<BlockState>[] around = new PalettedContainer[27];
        int i = 0;
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -1; z <= 1; z++) around[i++] = level.section(section.x() + x, section.y() + y, section.z() + z);
            }
        }
        return around;
    }

    private void sortTranslucentQuads(List<SectionPos> visible) {
        for (SectionPos section : visible) {
            SectionMesh mesh = meshes.get(section.asLong());
            VertexBuffer translucent = mesh.layers.get(RenderType.translucent());
            if (translucent == null || mesh.translucentQuads == null || position.equals(mesh.translucentSortedFrom)) continue;
            ByteBufferBuilder.Result order = mesh.translucentQuads.buildSortedIndexBuffer(translucentQuadOrder, sortingFrom(position, section));
            if (order == null) continue;
            translucent.bind();
            translucent.uploadIndexBuffer(order);
            mesh.translucentSortedFrom = position;
        }
        VertexBuffer.unbind();
    }

    private static VertexSorting sortingFrom(Vec3 camera, SectionPos section) {
        BlockPos origin = section.origin();
        return VertexSorting.byDistance((float) (camera.x - origin.getX()), (float) (camera.y - origin.getY()), (float) (camera.z - origin.getZ()));
    }

    private void drawLayer(RenderType layer, List<SectionPos> order, Matrix4f modelView, Matrix4f projection) {
        layer.setupRenderState();
        ShaderInstance shader = RenderSystem.getShader();
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, modelView, projection, Minecraft.getInstance().getWindow());
        shader.apply();
        Uniform sectionOffset = shader.CHUNK_OFFSET;
        for (SectionPos section : order) {
            VertexBuffer buffer = meshes.get(section.asLong()).layers.get(layer);
            if (buffer == null) continue;
            BlockPos origin = section.origin();
            if (sectionOffset != null) {
                sectionOffset.set((float) (origin.getX() - position.x), (float) (origin.getY() - position.y), (float) (origin.getZ() - position.z));
                sectionOffset.upload();
            }
            buffer.bind();
            buffer.draw();
        }
        if (sectionOffset != null) sectionOffset.set(0.0F, 0.0F, 0.0F);
        shader.clear();
        VertexBuffer.unbind();
        layer.clearRenderState();
    }

    private void forgetFarMeshes() {
        int sectionsInDistance = (2 * distanceInChunks + 1) * (2 * distanceInChunks + 1) * level.getSectionsCount();
        int kept = KEPT_MESHES_PER_SECTION_IN_DISTANCE * sectionsInDistance;
        if (meshes.size() <= kept) return;
        List<Long2ObjectMap.Entry<SectionMesh>> farthestFirst = new ArrayList<>(meshes.long2ObjectEntrySet());
        farthestFirst.sort(Comparator.comparingDouble(
            (Long2ObjectMap.Entry<SectionMesh> entry) -> SectionPos.of(entry.getLongKey()).center().distToCenterSqr(position)
        ).reversed());
        for (int i = 0; meshes.size() > kept - sectionsInDistance; i++) meshes.remove(farthestFirst.get(i).getLongKey()).close();
    }

    private static final class SectionMesh {
        private final PalettedContainer<BlockState>[] builtFrom;
        private final Map<RenderType, VertexBuffer> layers;
        private final @Nullable MeshData.SortState translucentQuads;
        private @Nullable Vec3 translucentSortedFrom;

        private SectionMesh(PalettedContainer<BlockState>[] builtFrom, Map<RenderType, VertexBuffer> layers, @Nullable MeshData.SortState translucentQuads) {
            this.builtFrom = builtFrom;
            this.layers = layers;
            this.translucentQuads = translucentQuads;
        }

        private boolean builtFrom(PalettedContainer<BlockState>[] sections) {
            for (int i = 0; i < sections.length; i++) {
                if (builtFrom[i] != sections[i]) return false;
            }
            return true;
        }

        private void close() {
            layers.values().forEach(VertexBuffer::close);
        }
    }

    private record MeshedSection(
        SectionPos section, PalettedContainer<BlockState>[] around, Vec3 camera, SectionCompiler.Results results, SectionBufferBuilderPack buffers
    ) {
        private SectionMesh upload() {
            Map<RenderType, VertexBuffer> layers = new HashMap<>();
            for (Map.Entry<RenderType, MeshData> layer : results.renderedLayers.entrySet()) {
                VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                layers.put(layer.getKey(), buffer);
                buffer.bind();
                buffer.upload(layer.getValue());
            }
            VertexBuffer.unbind();
            SectionMesh mesh = new SectionMesh(around, layers, results.transparencyState);
            mesh.translucentSortedFrom = camera;
            return mesh;
        }
    }
}
