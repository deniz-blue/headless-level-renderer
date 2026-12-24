package lt.tsx.hlr.render;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.slf4j.Logger;

final class SectionMeshes {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long UPLOAD_BUDGET_NANOS_PER_TASK = 3_000_000;
    private static final int QUEUED_SECTIONS = 64;
    private static final float RESHADE_AFTER_TURN_COS = (float) Math.cos(Math.toRadians(2.0) / 2.0);
    private static final AtomicLong NEXT_VERSION = new AtomicLong();

    private final ViewColumns columns;
    private final SectionCopies copies;
    private final Supplier<SubLevelPlots> plots;
    private final boolean smoothLighting;
    private final boolean bakesPlotShade;
    private final Executor renderThread;

    private final Set<Long> meshedColumns = ConcurrentHashMap.newKeySet();
    private final LongSet pending = new LongOpenHashSet();
    private final LongSet outOfSight = new LongOpenHashSet();
    private List<Viewpoint.Framing> outOfSightFor = List.of();
    private final Long2ObjectMap<Quaternionf> rotationShadedFor = new Long2ObjectOpenHashMap<>();
    private final Queue<QueuedSection> queue = new ConcurrentLinkedQueue<>();
    private final Map<Long, Long> unfinished = new ConcurrentHashMap<>();
    private final Map<Long, Long> versionsMeshedFrom = new ConcurrentHashMap<>();
    private final Queue<MeshedSection> meshed = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean uploadScheduled = new AtomicBoolean();
    private final UploadedSections uploaded = new UploadedSections();
    private volatile boolean closed;

    private record QueuedSection(SectionPos pos, Vec3 eye) {
    }

    private record Candidate(long key, boolean visible, double distanceSquared, Vec3 eye) {
        private static final Comparator<Candidate> MESHING_ORDER =
            Comparator.comparing((Candidate candidate) -> !candidate.visible()).thenComparingDouble(Candidate::distanceSquared);
    }

    SectionMeshes(ViewColumns columns, SectionCopies copies, Supplier<SubLevelPlots> plots, boolean smoothLighting, boolean bakesPlotShade, Executor renderThread) {
        this.columns = columns;
        this.copies = copies;
        this.plots = plots;
        this.smoothLighting = smoothLighting;
        this.bakesPlotShade = bakesPlotShade;
        this.renderThread = renderThread;
    }

    static long nextVersion() {
        return NEXT_VERSION.incrementAndGet();
    }

    UploadedSections uploaded() {
        return uploaded;
    }

    void takeBackQueued() {
        QueuedSection queued;
        while ((queued = queue.poll()) != null) {
            long key = queued.pos().asLong();
            if (unfinished.containsKey(key)) pending.add(key);
        }
    }

    void forgetColumnsExcept(Predicate<Long> needed) {
        LongSet unneeded = new LongOpenHashSet();
        for (long column : meshedColumns) if (plots.get().at(column) == null && !needed.test(column)) unneeded.add(column);
        forgetColumns(unneeded);
    }

    void forgetColumn(long column) {
        forgetColumns(LongSet.of(column));
    }

    private void forgetColumns(LongSet columns) {
        LongSet forgotten = new LongOpenHashSet();
        for (long column : columns) if (meshedColumns.remove(column)) forgotten.add(column);
        if (forgotten.isEmpty()) return;
        for (long column : forgotten) rotationShadedFor.remove(column);
        pending.removeIf((long section) -> forgotten.contains(columnOf(section)));
        outOfSight.removeIf((long section) -> forgotten.contains(columnOf(section)));
        unfinished.keySet().removeIf(section -> forgotten.contains(columnOf(section)));
        versionsMeshedFrom.keySet().removeIf(section -> forgotten.contains(columnOf(section)));
        for (long column : forgotten) {
            for (int y = copies.minSection(); y < copies.maxSection(); y++) {
                meshed.add(MeshedSection.empty(SectionPos.of(ChunkPos.getX(column), y, ChunkPos.getZ(column)), NEXT_VERSION.incrementAndGet()));
            }
        }
        scheduleUpload();
    }

    boolean hasColumn(long column) {
        return meshedColumns.contains(column);
    }

    void addColumn(long column) {
        if (meshedColumns.add(column)) markColumn(column);
    }

    void columnCopied(long column) {
        if (!meshedColumns.contains(column)) return;
        for (int y = copies.minSection(); y < copies.maxSection(); y++) mark(SectionPos.asLong(ChunkPos.getX(column), y, ChunkPos.getZ(column)));
    }

    void sectionCopied(long section) {
        if (meshedColumns.contains(columnOf(section))) mark(section);
    }

    void reshadeIfTurned(SubLevelPlot plot) {
        if (!bakesPlotShade) return;
        Quaternionf rotation = plot.rotation();
        for (LevelChunk chunk : plot.chunks()) {
            long column = chunk.getPos().toLong();
            Quaternionf shadedFor = rotationShadedFor.get(column);
            if (shadedFor != null && Math.abs(shadedFor.dot(rotation)) >= RESHADE_AFTER_TURN_COS) continue;
            rotationShadedFor.put(column, rotation);
            if (shadedFor != null) markColumn(column);
        }
    }

    boolean isUnfinishedFor(Viewpoint viewpoint, long requestedAt) {
        SubLevelPlots plots = this.plots.get();
        for (long key : unfinished.keySet()) {
            if (versionsMeshedFrom.getOrDefault(key, 0L) > requestedAt) continue;
            SectionPos pos = SectionPos.of(key);
            if (viewpoint.hasInRange(pos, plots) && viewpoint.mayShow(pos, plots)) return true;
        }
        return false;
    }

    void queueNearest(List<Viewpoint> viewpoints) {
        List<Viewpoint> wanting = viewpoints.stream().filter(Viewpoint::wantsFrames).toList();
        if (!wanting.isEmpty()) reconsiderOutOfSightIfFramedDifferently(wanting);
        if (!pending.isEmpty() && !wanting.isEmpty()) {
            SubLevelPlots plots = this.plots.get();
            PriorityQueue<Candidate> nearest = new PriorityQueue<>(Candidate.MESHING_ORDER.reversed());
            LongIterator keys = pending.iterator();
            while (keys.hasNext()) {
                long key = keys.nextLong();
                Candidate candidate = candidate(key, wanting, plots);
                if (candidate == null) {
                    if (plots.at(SectionPos.of(key)) == null) {
                        keys.remove();
                        outOfSight.add(key);
                    }
                    continue;
                }
                nearest.add(candidate);
                if (nearest.size() > QUEUED_SECTIONS) nearest.poll();
            }
            List<Candidate> order = new ArrayList<>(nearest);
            order.sort(Candidate.MESHING_ORDER);
            for (Candidate candidate : order) {
                pending.remove(candidate.key());
                queue.add(new QueuedSection(SectionPos.of(candidate.key()), candidate.eye()));
            }
        }
        startQueued();
    }

    private void reconsiderOutOfSightIfFramedDifferently(List<Viewpoint> wanting) {
        List<Viewpoint.Framing> framings = wanting.stream().map(Viewpoint::framing).toList();
        if (framings.equals(outOfSightFor)) return;
        pending.addAll(outOfSight);
        outOfSight.clear();
        outOfSightFor = framings;
    }

    private Candidate candidate(long key, List<Viewpoint> wanting, SubLevelPlots plots) {
        SectionPos pos = SectionPos.of(key);
        Vec3 centre = plots.worldCentre(pos);
        Candidate best = null;
        for (Viewpoint viewpoint : wanting) {
            if (!viewpoint.hasInRange(pos, plots)) continue;
            boolean visible = viewpoint.mayShow(pos, plots);
            if (!visible && !viewpoint.streaming()) continue;
            Vec3 eye = MinecraftPoses.positionOf(viewpoint.pose());
            Candidate candidate = new Candidate(key, visible, centre.distanceToSqr(eye), eye);
            if (best == null || Candidate.MESHING_ORDER.compare(candidate, best) < 0) best = candidate;
        }
        return best;
    }

    private void startQueued() {
        while (!closed && !queue.isEmpty()) {
            SectionBufferBuilderPack pack = SectionMeshing.takePack();
            if (pack == null) return;
            QueuedSection queued = queue.poll();
            if (queued == null) {
                SectionMeshing.returnPack(pack);
                return;
            }
            start(queued, pack);
        }
    }

    private void start(QueuedSection queued, SectionBufferBuilderPack pack) {
        SectionPos pos = queued.pos();
        Long marked = unfinished.get(pos.asLong());
        long version = NEXT_VERSION.incrementAndGet();
        SubLevelPlots plots = this.plots.get();
        SubLevelPlot plot = plots.at(pos);
        Quaternionf plotRotation = plot == null || !bakesPlotShade ? null : plot.rotation();
        SectionMeshing.mesh(columns, copies, pos, smoothLighting, plotRotation, UploadedSections.sortingFrom(plots.eyeFor(pos, queued.eye()), pos), pack).whenComplete((results, failure) -> {
            if (failure != null) {
                LOGGER.error("Meshing section {} failed", pos, failure);
                pack.discardAll();
                SectionMeshing.returnPack(pack);
                startQueued();
            } else {
                meshed.add(new MeshedSection(pos, version, results, pack));
                scheduleUpload();
            }
            versionsMeshedFrom.merge(pos.asLong(), version, Math::max);
            if (marked != null) unfinished.remove(pos.asLong(), marked);
        });
    }

    private void markColumn(long column) {
        for (int y = copies.minSection(); y < copies.maxSection(); y++) {
            SectionCopies.SectionCopy copy = copies.section(ChunkPos.getX(column), y, ChunkPos.getZ(column));
            if (copy != null && !copy.isAir()) mark(SectionPos.asLong(ChunkPos.getX(column), y, ChunkPos.getZ(column)));
        }
    }

    private void mark(long section) {
        outOfSight.remove(section);
        SectionCopies.SectionCopy copy = copies.section(SectionPos.x(section), SectionPos.y(section), SectionPos.z(section));
        if (copy != null && !copy.isAir()) {
            pending.add(section);
            unfinished.put(section, NEXT_VERSION.incrementAndGet());
            return;
        }
        pending.remove(section);
        unfinished.remove(section);
        meshed.add(MeshedSection.empty(SectionPos.of(section), NEXT_VERSION.incrementAndGet()));
        scheduleUpload();
    }

    private static long columnOf(long section) {
        return ChunkPos.asLong(SectionPos.x(section), SectionPos.z(section));
    }

    private void scheduleUpload() {
        if (uploadScheduled.compareAndSet(false, true)) renderThread.execute(this::uploadWithinBudget);
    }

    private void uploadWithinBudget() {
        uploadScheduled.set(false);
        if (!upload(System.nanoTime() + UPLOAD_BUDGET_NANOS_PER_TASK)) scheduleUpload();
        startQueued();
    }

    void uploadAll() {
        upload(Long.MAX_VALUE);
    }

    private boolean upload(long deadlineNanos) {
        MeshedSection section;
        while (System.nanoTime() < deadlineNanos && (section = meshed.poll()) != null) {
            try {
                boolean wanted = section.results() == null || meshedColumns.contains(columnOf(section.pos().asLong()));
                if (!closed && wanted) uploaded.upload(section);
            } finally {
                section.release();
            }
        }
        return meshed.isEmpty();
    }

    void closeOnRenderThread() {
        closed = true;
        uploadAll();
        uploaded.close();
    }
}
