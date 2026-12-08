package lt.tsx.headlessmc.render;

import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.core.SectionPos;
import org.jspecify.annotations.Nullable;

final class SectionMeshing {
    private static final int THREADS = Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
    private static final int MAX_PACKS = THREADS * 2;
    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(
        THREADS, Thread.ofPlatform().name("Section meshing ", 1).daemon().factory()
    );
    private static final Map<Boolean, SectionCompiler> COMPILERS = new ConcurrentHashMap<>();
    private static final Queue<SectionBufferBuilderPack> FREE_PACKS = new ConcurrentLinkedQueue<>();
    private static final AtomicInteger PACKS_MADE = new AtomicInteger();

    private SectionMeshing() {
    }

    static @Nullable SectionBufferBuilderPack takePack() {
        SectionBufferBuilderPack pack = FREE_PACKS.poll();
        if (pack != null) return pack;
        if (PACKS_MADE.incrementAndGet() <= MAX_PACKS) return new SectionBufferBuilderPack();
        PACKS_MADE.decrementAndGet();
        return null;
    }

    static void returnPack(SectionBufferBuilderPack pack) {
        pack.clearAll();
        FREE_PACKS.add(pack);
    }

    static CompletableFuture<SectionCompiler.Results> mesh(
        SectionCopies copies, SectionPos section, boolean smoothLighting, VertexSorting sorting, SectionBufferBuilderPack pack
    ) {
        CopiedSectionRegion region = CopiedSectionRegion.of(copies);
        return CompletableFuture.supplyAsync(() -> compiler(smoothLighting).compile(section, region, sorting, pack), WORKERS);
    }

    private static SectionCompiler compiler(boolean smoothLighting) {
        return COMPILERS.computeIfAbsent(smoothLighting, smooth -> {
            Minecraft minecraft = Minecraft.getInstance();
            ModelManager models = minecraft.getModelManager();
            return new SectionCompiler(
                smooth, minecraft.options.cutoutLeaves().get(), models.getBlockStateModelSet(), models.getFluidStateModelSet(), minecraft.getBlockColors()
            );
        });
    }
}
