package lt.tsx.hlr.render.server;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.authlib.minecraft.MinecraftSessionService;
import com.mojang.logging.LogUtils;
import lt.tsx.hlr.render.UnsafeAllocation;
import lt.tsx.hlr.render.SurfacelessGlContext;
import java.io.IOException;
import java.net.Proxy;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import net.minecraft.Util;
import net.minecraft.client.CommandHistory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.SkinManager;
import net.minecraft.client.Options;
import net.minecraft.client.color.block.BlockColors;
import com.mojang.authlib.minecraft.UserApiService;
import net.minecraft.client.color.item.ItemColors;
import net.minecraft.client.gui.font.FontManager;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.MapDecorationTextureManager;
import net.minecraft.client.resources.PaintingTextureManager;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.ClientPackSource;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleReloadInstance;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.neoforged.neoforge.resource.ResourcePackLoader;
import net.minecraft.util.Unit;
import net.neoforged.fml.config.ConfigTracker;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLPaths;
import net.minecraft.client.resources.FoliageColorReloadListener;
import net.minecraft.client.resources.GrassColorReloadListener;
import net.neoforged.neoforge.client.DimensionSpecialEffectsManager;
import net.neoforged.neoforge.client.NamedRenderTypeManager;
import net.neoforged.neoforge.client.extensions.common.ClientExtensionsManager;
import org.lwjgl.opengl.GL11;
import org.slf4j.Logger;

public final class HeadlessClient implements Executor {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final BlockingQueue<Runnable> tasks = new LinkedBlockingQueue<>();
    private final CompletableFuture<Void> started = new CompletableFuture<>();

    private HeadlessClient() {
    }

    public static HeadlessClient start(Path gameDirectory, MinecraftSessionService sessionService, Proxy proxy) {
        HeadlessClient client = new HeadlessClient();
        Thread thread = new Thread(() -> client.run(gameDirectory, sessionService, proxy), "Headless client render thread");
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

    private void run(Path gameDirectory, MinecraftSessionService sessionService, Proxy proxy) {
        try {
            long start = System.nanoTime();
            SurfacelessGlContext.makeCurrentOnThisThread();
            RenderSystem.initRenderThread();
            Tesselator.init();
            loadRenderingResources(gameDirectory, sessionService, proxy);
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

    private void takeTasksFor(Minecraft minecraft) {
        minecraft.gameThread = Thread.currentThread();
        // Minecraft.execute from any other thread ends in this queue's add.
        minecraft.pendingRunnables = new ConcurrentLinkedQueue<>() {
            @Override
            public boolean add(Runnable task) {
                HeadlessClient.this.execute(task);
                return true;
            }
        };
    }

    private void loadRenderingResources(Path gameDirectory, MinecraftSessionService sessionService, Proxy proxy) throws IOException {
        ConfigTracker.INSTANCE.loadConfigs(ModConfig.Type.CLIENT, FMLPaths.CONFIGDIR.get());
        Minecraft minecraft = UnsafeAllocation.withoutConstructor(Minecraft.class);
        Minecraft.instance = minecraft;
        takeTasksFor(minecraft);
        minecraft.proxy = proxy;
        minecraft.options = new Options(minecraft, gameDirectory.toFile());
        minecraft.commandHistory = new CommandHistory(gameDirectory);
        minecraft.userPropertiesFuture = CompletableFuture.completedFuture(UserApiService.OFFLINE_PROPERTIES);
        ItemBlockRenderTypes.setFancy(Minecraft.useFancyGraphics());
        PackRepository packs = new PackRepository(
            new ClientPackSource(gameDirectory.toAbsolutePath().resolve("assets"), LevelStorageSource.parseValidator(gameDirectory.resolve("allowed_symlinks.txt")))
        );
        ResourcePackLoader.populatePackRepository(packs, PackType.CLIENT_RESOURCES, false);
        packs.reload();
        ReloadableResourceManager resources = new ReloadableResourceManager(PackType.CLIENT_RESOURCES);
        resources.createReload(Runnable::run, Runnable::run, CompletableFuture.completedFuture(Unit.INSTANCE), packs.openAllSelected()).done().join();
        minecraft.resourceManager = resources;
        minecraft.textureManager = new TextureManager(resources);
        minecraft.skinManager = new SkinManager(minecraft.textureManager, gameDirectory.resolve("assets").resolve("skins"), sessionService, this);
        NamedRenderTypeManager.init();
        collectClientExtensions();
        ClientExtensionsManager.init();
        DimensionSpecialEffectsManager.init();
        minecraft.fontManager = new FontManager(minecraft.textureManager);
        minecraft.font = minecraft.fontManager.createFont();
        BlockColors blockColors = BlockColors.createDefault();
        minecraft.blockColors = blockColors;
        minecraft.itemColors = ItemColors.createDefault(blockColors);
        minecraft.modelManager = new ModelManager(minecraft.textureManager, blockColors, minecraft.options.mipmapLevels().get());
        minecraft.entityModels = new EntityModelSet();
        minecraft.blockEntityRenderDispatcher = new BlockEntityRenderDispatcher(
            minecraft.font, minecraft.entityModels, minecraft::getBlockRenderer, minecraft::getItemRenderer, minecraft::getEntityRenderDispatcher
        );
        BlockEntityWithoutLevelRenderer itemBlockEntities = new BlockEntityWithoutLevelRenderer(minecraft.blockEntityRenderDispatcher, minecraft.entityModels);
        minecraft.itemRenderer = new ItemRenderer(minecraft, minecraft.textureManager, minecraft.modelManager, minecraft.itemColors, itemBlockEntities);
        minecraft.blockRenderer = new BlockRenderDispatcher(minecraft.modelManager.getBlockModelShaper(), itemBlockEntities, blockColors);
        minecraft.entityRenderDispatcher = new EntityRenderDispatcher(
            minecraft, minecraft.textureManager, minecraft.itemRenderer, minecraft.blockRenderer, minecraft.font, minecraft.options, minecraft.entityModels
        );
        minecraft.paintingTextures = new PaintingTextureManager(minecraft.textureManager);
        minecraft.mapDecorationTextures = new MapDecorationTextureManager(minecraft.textureManager);
        ParticleEngine particleEngine = new ParticleEngine(null, minecraft.textureManager);
        reload(
            resources,
            minecraft.fontManager, new GrassColorReloadListener(), new FoliageColorReloadListener(), minecraft.modelManager, minecraft.entityModels,
            minecraft.blockEntityRenderDispatcher, itemBlockEntities, minecraft.itemRenderer, minecraft.blockRenderer, minecraft.entityRenderDispatcher,
            minecraft.paintingTextures, minecraft.mapDecorationTextures, particleEngine
        );
        minecraft.particleEngine = particleEngine;
        minecraft.gameRenderer = new GameRenderer(minecraft, null, resources, null);
        minecraft.gameRenderer.reloadShaders(resources);
    }

    // NeoForge asks items, blocks and fluids for their client extensions while registering them, and only on a client.
    @SuppressWarnings("removal")
    private static void collectClientExtensions() {
        try {
            ClientExtensionsManager.earlyInit();
        } catch (RuntimeException | LinkageError e) {
            LOGGER.error("Collecting client extensions failed; level views draw some items and fluids without them", e);
        }
    }

    private void reload(ResourceManager resources, PreparableReloadListener... listeners) {
        for (PreparableReloadListener listener : listeners) {
            ReloadInstance reload = SimpleReloadInstance.create(
                resources, List.of(listener), Util.backgroundExecutor(), tasks::add, CompletableFuture.completedFuture(Unit.INSTANCE), false
            );
            while (!reload.isDone()) {
                Runnable task = pollTask();
                if (task != null) task.run();
            }
            reload.done().join();
        }
    }

    private Runnable pollTask() {
        try {
            return tasks.poll(10, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
