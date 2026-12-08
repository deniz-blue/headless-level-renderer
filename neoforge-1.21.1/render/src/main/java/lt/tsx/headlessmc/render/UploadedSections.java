package lt.tsx.headlessmc.render;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexSorting;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

final class UploadedSections implements AutoCloseable {
    private static final double RESORT_AFTER_BLOCKS = 1.0;
    private static final int RESORTED_SECTIONS = 15;

    private final ByteBufferBuilder sortedIndices = new ByteBufferBuilder(RenderType.translucent().bufferSize());
    private final Long2ObjectMap<Section> sections = new Long2ObjectOpenHashMap<>();

    static final class Section {
        private final SectionPos pos;
        private final long version;
        private final Map<RenderType, VertexBuffer> layers;
        private final MeshData.@Nullable SortState sortState;
        private @Nullable Vec3 sortedFrom;

        private Section(SectionPos pos, long version, Map<RenderType, VertexBuffer> layers, MeshData.@Nullable SortState sortState) {
            this.pos = pos;
            this.version = version;
            this.layers = layers;
            this.sortState = sortState;
        }

        SectionPos pos() {
            return pos;
        }

        @Nullable VertexBuffer layer(RenderType layer) {
            return layers.get(layer);
        }

        private boolean sortedNear(Vec3 eye) {
            return sortedFrom != null && sortedFrom.distanceToSqr(eye) < RESORT_AFTER_BLOCKS * RESORT_AFTER_BLOCKS;
        }

        private void close() {
            layers.values().forEach(VertexBuffer::close);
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
        Map<RenderType, VertexBuffer> layers = new HashMap<>();
        LevelViewDrawing.run(() -> {
            for (Map.Entry<RenderType, MeshData> layer : meshed.results().renderedLayers.entrySet()) {
                VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                layers.put(layer.getKey(), buffer);
                buffer.bind();
                buffer.upload(layer.getValue());
            }
            VertexBuffer.unbind();
        });
        sections.put(key, new Section(meshed.pos(), meshed.version(), layers, meshed.results().transparencyState));
    }

    void sortTranslucentNearest(Vec3 eye, List<Section> inRange) {
        inRange.stream()
            .filter(section -> section.sortState != null && section.layers.containsKey(RenderType.translucent()))
            .sorted(Comparator.comparingDouble(section -> section.pos.center().distToCenterSqr(eye)))
            .limit(RESORTED_SECTIONS)
            .filter(section -> !section.sortedNear(eye))
            .forEach(section -> {
                section.sortedFrom = eye;
                ByteBufferBuilder.Result indices = section.sortState.buildSortedIndexBuffer(sortedIndices, sortingFrom(eye, section.pos));
                if (indices == null) return;
                VertexBuffer buffer = section.layers.get(RenderType.translucent());
                buffer.bind();
                buffer.uploadIndexBuffer(indices);
            });
        VertexBuffer.unbind();
    }

    @Override
    public void close() {
        sections.values().forEach(Section::close);
        sections.clear();
        sortedIndices.close();
    }
}
