package lt.tsx.headlessmc.render.server;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import lt.tsx.headlessmc.render.SurfacelessGlContext;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.ClientPackSource;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleReloadInstance;
import net.minecraft.util.Unit;
import net.neoforged.fml.config.ConfigTracker;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLPaths;
import net.minecraft.client.resources.FoliageColorReloadListener;
import net.minecraft.client.resources.GrassColorReloadListener;
import net.neoforged.neoforge.client.DimensionSpecialEffectsManager;
import net.neoforged.neoforge.client.extensions.common.ClientExtensionsManager;
import org.lwjgl.opengl.GL11;
import org.slf4j.Logger;
import sun.misc.Unsafe;

public final class HeadlessClient implements Executor {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final BlockingQueue<Runnable> tasks = new LinkedBlockingQueue<>();
    private final CompletableFuture<Void> started = new CompletableFuture<>();

    private HeadlessClient() {
    }

    public static HeadlessClient start(Path gameDirectory) {
        HeadlessClient client = new HeadlessClient();
        Thread thread = new Thread(() -> client.run(gameDirectory), "Headless client render thread");
        thread.setDaemon(true);
        thread.start();
        return client;
    }

    public boolean isStarted() {
        return started.isDone() && !started.isCompletedExceptionally();
    }

    public Optional<Throwable> startFailure() {
        return started.handle((ignored, failure) -> Optional.ofNullable(failure)).getNow(Optional.empty());
    }

    @Override
    public void execute(Runnable task) {
        started.thenRun(() -> tasks.add(() -> {
            try {
                task.run();
            } catch (RuntimeException e) {
                LOGGER.error("A task on the headless client render thread failed", e);
            }
        }));
    }

    private void run(Path gameDirectory) {
        try {
            long start = System.nanoTime();
            SurfacelessGlContext.makeCurrentOnThisThread();
            RenderSystem.initRenderThread();
            loadRenderingResources(gameDirectory);
            LOGGER.info("Headless client started on {} in {} ms", GL11.glGetString(GL11.GL_RENDERER), (System.nanoTime() - start) / 1_000_000);
            started.complete(null);
        } catch (Throwable e) {
            started.completeExceptionally(e);
            return;
        }
        while (true) takeTask().run();
    }

    private Runnable takeTask() {
        try {
            return tasks.take();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private void loadRenderingResources(Path gameDirectory) throws IOException {
        ConfigTracker.INSTANCE.loadConfigs(ModConfig.Type.CLIENT, FMLPaths.CONFIGDIR.get());
        Minecraft minecraft = allocateWithoutConstructor(Minecraft.class);
        Minecraft.instance = minecraft;
        minecraft.options = new Options(minecraft, gameDirectory.toFile());
        ResourceManager resources = new MultiPackResourceManager(
            PackType.CLIENT_RESOURCES, List.of(ClientPackSource.createVanillaPackSource(gameDirectory.resolve("assets")))
        );
        minecraft.textureManager = new TextureManager(resources);
        ClientExtensionsManager.init();
        DimensionSpecialEffectsManager.init();
        BlockColors blockColors = BlockColors.createDefault();
        minecraft.modelManager = new ModelManager(minecraft.textureManager, blockColors, minecraft.options.mipmapLevels().get());
        reload(resources, minecraft.modelManager);
        reload(resources, new GrassColorReloadListener());
        reload(resources, new FoliageColorReloadListener());
        minecraft.blockRenderer = new BlockRenderDispatcher(minecraft.modelManager.getBlockModelShaper(), null, blockColors);
        reload(resources, minecraft.blockRenderer);
        GameRenderer gameRenderer = allocateWithoutConstructor(GameRenderer.class);
        gameRenderer.lightTexture = new LightTexture(gameRenderer, minecraft);
        minecraft.gameRenderer = gameRenderer;
        GameRenderer.positionShader = new ShaderInstance(resources, "position", DefaultVertexFormat.POSITION);
        GameRenderer.positionTexColorShader = new ShaderInstance(resources, "position_tex_color", DefaultVertexFormat.POSITION_TEX_COLOR);
        GameRenderer.rendertypeSolidShader = new ShaderInstance(resources, "rendertype_solid", DefaultVertexFormat.BLOCK);
        GameRenderer.rendertypeCutoutMippedShader = new ShaderInstance(resources, "rendertype_cutout_mipped", DefaultVertexFormat.BLOCK);
        GameRenderer.rendertypeCutoutShader = new ShaderInstance(resources, "rendertype_cutout", DefaultVertexFormat.BLOCK);
        GameRenderer.rendertypeTranslucentShader = new ShaderInstance(resources, "rendertype_translucent", DefaultVertexFormat.BLOCK);
        GameRenderer.rendertypeTripwireShader = new ShaderInstance(resources, "rendertype_tripwire", DefaultVertexFormat.BLOCK);
    }

    private void reload(ResourceManager resources, PreparableReloadListener listener) {
        ReloadInstance reload = SimpleReloadInstance.create(
            resources, List.of(listener), Util.backgroundExecutor(), tasks::add, CompletableFuture.completedFuture(Unit.INSTANCE), false
        );
        while (!reload.isDone()) {
            Runnable task = pollTask();
            if (task != null) task.run();
        }
        reload.done().join();
    }

    private Runnable pollTask() {
        try {
            return tasks.poll(10, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static <T> T allocateWithoutConstructor(Class<T> type) {
        try {
            Field field = Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            return type.cast(((Unsafe) field.get(null)).allocateInstance(type));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
