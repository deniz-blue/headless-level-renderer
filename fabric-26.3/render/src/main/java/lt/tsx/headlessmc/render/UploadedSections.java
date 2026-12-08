package lt.tsx.headlessmc.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.IndexType;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

final class UploadedSections implements AutoCloseable {
    private static final double RESORT_AFTER_BLOCKS = 1.0;
    private static final int RESORTED_SECTIONS = 15;

    private final ByteBufferBuilder sortedIndices = new ByteBufferBuilder(ChunkSectionLayer.TRANSLUCENT.bufferSize());
    private final Long2ObjectMap<Section> sections = new Long2ObjectOpenHashMap<>();

    static final class Layer {
        private final GpuBuffer vertices;
        private @Nullable GpuBuffer indices;
        private final @Nullable IndexType indexType;
        private final int indexCount;

        private Layer(GpuBuffer vertices, @Nullable GpuBuffer indices, @Nullable IndexType indexType, int indexCount) {
            this.vertices = vertices;
            this.indices = indices;
            this.indexType = indexType;
            this.indexCount = indexCount;
        }

        GpuBuffer vertices() {
            return vertices;
        }

        @Nullable GpuBuffer indices() {
            return indices;
        }

        @Nullable IndexType indexType() {
            return indices == null ? null : indexType;
        }

        int indexCount() {
            return indexCount;
        }

        private void close() {
            vertices.close();
            if (indices != null) indices.close();
        }
    }

    static final class Section {
        private final SectionPos pos;
        private final long version;
        private final Map<ChunkSectionLayer, Layer> layers;
        private final MeshData.@Nullable SortState sortState;
        private @Nullable Vec3 sortedFrom;

        private Section(SectionPos pos, long version, Map<ChunkSectionLayer, Layer> layers, MeshData.@Nullable SortState sortState) {
            this.pos = pos;
            this.version = version;
            this.layers = layers;
            this.sortState = sortState;
        }

        SectionPos pos() {
            return pos;
        }

        @Nullable Layer layer(ChunkSectionLayer layer) {
            return layers.get(layer);
        }

        private boolean sortedNear(Vec3 eye) {
            return sortedFrom != null && sortedFrom.distanceToSqr(eye) < RESORT_AFTER_BLOCKS * RESORT_AFTER_BLOCKS;
        }

        private void close() {
            layers.values().forEach(Layer::close);
        }
    }

    static VertexSorting sortingFrom(Vec3 eye, SectionPos section) {
        BlockPos origin = section.origin();
        return VertexSorting.byDistance((float) (eye.x - origin.getX()), (float) (eye.y - origin.getY()), (float) (eye.z - origin.getZ()));
    }

    Collection<Section> all() {
        return sections.values();
    }

    void upload(MeshedSection meshed) {
        long key = meshed.pos().asLong();
        Section old = sections.get(key);
        if (old != null && old.version > meshed.version()) return;
        if (old != null) {
            old.close();
            sections.remove(key);
        }
        if (meshed.results() == null || meshed.results().renderedLayers.isEmpty()) return;
        Map<ChunkSectionLayer, Layer> layers = new EnumMap<>(ChunkSectionLayer.class);
        meshed.results().renderedLayers.forEach((layer, mesh) -> layers.put(layer, upload(mesh)));
        sections.put(key, new Section(meshed.pos(), meshed.version(), layers, meshed.results().transparencyState));
    }

    private static Layer upload(MeshData mesh) {
        GpuDevice device = RenderSystem.getDevice();
        GpuBuffer vertices = device.createBuffer(() -> "Level view section vertices", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
        GpuBuffer indices = mesh.indexBuffer() == null ? null : uploadIndices(mesh.indexBuffer());
        return new Layer(vertices, indices, mesh.drawState().indexType(), mesh.drawState().indexCount());
    }

    private static GpuBuffer uploadIndices(java.nio.ByteBuffer indices) {
        return RenderSystem.getDevice().createBuffer(() -> "Level view section indices", GpuBuffer.USAGE_INDEX, indices);
    }

    void sortTranslucentNearest(Vec3 eye, List<Section> inRange) {
        inRange.stream()
            .filter(section -> section.sortState != null && section.layers.containsKey(ChunkSectionLayer.TRANSLUCENT))
            .sorted(Comparator.comparingDouble(section -> section.pos.center().distToCenterSqr(eye)))
            .limit(RESORTED_SECTIONS)
            .filter(section -> !section.sortedNear(eye))
            .forEach(section -> {
                section.sortedFrom = eye;
                try (ByteBufferBuilder.Result indices = section.sortState.buildSortedIndexBuffer(sortedIndices, sortingFrom(eye, section.pos))) {
                    if (indices == null) return;
                    Layer layer = section.layers.get(ChunkSectionLayer.TRANSLUCENT);
                    if (layer.indices != null) layer.indices.close();
                    layer.indices = uploadIndices(indices.byteBuffer());
                }
            });
    }

    @Override
    public void close() {
        sections.values().forEach(Section::close);
        sections.clear();
        sortedIndices.close();
    }
}
