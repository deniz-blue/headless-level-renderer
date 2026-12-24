package lt.tsx.hlr.render;

import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.SectionPos;
import org.jetbrains.annotations.Nullable;

import org.joml.Quaternionfc;

final class SectionMeshing {
    private static final int THREADS = Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
    private static final int MAX_PACKS = THREADS * 2;
    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(
        THREADS, Thread.ofPlatform().name("Section meshing ", 1).daemon().factory()
    );
    private static final ThreadLocal<SectionCompiler> COMPILERS = ThreadLocal.withInitial(() -> {
        Minecraft minecraft = Minecraft.getInstance();
        return new SectionCompiler(minecraft.getBlockRenderer(), minecraft.getBlockEntityRenderDispatcher());
    });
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

    static void closeFreePacks() {
        SectionBufferBuilderPack pack;
        while ((pack = FREE_PACKS.poll()) != null) {
            pack.close();
            PACKS_MADE.decrementAndGet();
        }
    }

    static void returnPack(SectionBufferBuilderPack pack) {
        pack.clearAll();
        FREE_PACKS.add(pack);
    }

    static CompletableFuture<SectionCompiler.Results> mesh(
        ViewColumns columns, SectionCopies copies, SectionPos section, boolean smoothLighting, @Nullable Quaternionfc plotRotation, VertexSorting sorting, SectionBufferBuilderPack pack
    ) {
        LevelSectionRegion region = new LevelSectionRegion(copies, section, smoothLighting, plotRotation);
        return CompletableFuture.supplyAsync(
            () -> columns.readFromAnotherThread(() -> LevelViewDrawing.call(() -> COMPILERS.get().compile(section, region, sorting, pack))), WORKERS
        );
    }
}
