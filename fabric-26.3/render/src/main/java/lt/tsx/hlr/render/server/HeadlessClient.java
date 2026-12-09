package lt.tsx.hlr.render.server;

import com.mojang.authlib.minecraft.UserApiService;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.device.GpuDebugOptions;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.backend.opengl.GlBackend;
import java.io.IOException;
import java.net.Proxy;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import lt.tsx.hlr.render.UnsafeAllocation;
import net.fabricmc.fabric.impl.resource.pack.ModResourcePackCreator;
import net.minecraft.client.Camera;
import net.minecraft.client.ClientBootstrap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.font.FontManager;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.ClientPackSource;
import net.minecraft.client.resources.DryFoliageColorReloadListener;
import net.minecraft.client.resources.FoliageColorReloadListener;
import net.minecraft.client.resources.GrassColorReloadListener;
import net.minecraft.client.resources.MapTextureManager;
import net.minecraft.client.resources.SkinManager;
import net.minecraft.client.resources.model.sprite.AtlasManager;
import net.minecraft.client.resources.model.EquipmentAssetManager;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.palette.PalettedTextureManager;
import net.minecraft.client.renderer.MapRenderer;
import net.minecraft.server.Services;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.util.Unit;
import net.minecraft.util.Util;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.lwjgl.sdl.SDLHints;
import org.slf4j.Logger;

public final class HeadlessClient implements Executor {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final BlockingQueue<Runnable> tasks = new LinkedBlockingQueue<>();
    private final CompletableFuture<Void> started = new CompletableFuture<>();

    private HeadlessClient() {
    }

    public static HeadlessClient start(Path gameDirectory, Services services, Proxy proxy) {
        HeadlessClient client = new HeadlessClient();
        Thread thread = new Thread(() -> client.run(gameDirectory.toAbsolutePath(), services, proxy), "Headless client render thread");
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

    private void run(Path gameDirectory, Services services, Proxy proxy) {
        try {
            long start = System.nanoTime();
            ClientBootstrap.bootstrap();
            GpuDevice device = createDevice();
            loadRenderingResources(gameDirectory, services, proxy);
            LOGGER.info("Headless client started on {} in {} ms", device.getDeviceInfo().name(), (System.nanoTime() - start) / 1_000_000);
            started.complete(null);
        } catch (Throwable e) {
            LOGGER.error("The headless client failed to start", e);
            started.completeExceptionally(e);
            return;
        }
        while (true) takeTask().run();
    }

    private static GpuDevice createDevice() throws Exception {
        // SDL's offscreen video driver creates an OpenGL context through EGL without any display server.
        SDLHints.SDL_SetHint(SDLHints.SDL_HINT_VIDEO_DRIVER, "offscreen");
        RenderSystem.initBackendSystem();
        RenderSystem.initRenderThread();
        GlBackend backend = new GlBackend();
        backend.loadLibrary();
        GpuDevice device = backend.createDevice(new GpuDebugOptions(0, false, false, false));
        RenderSystem.initRenderer(device);
        return device;
    }

    // The server jar has an assets root of its own, and the game finds that one first and never reaches the client jar's.
    private static Path vanillaAssets(Path gameDirectory) throws IOException {
        Optional<Path> clientJar = ClientClassesOnServer.fetchedClientJar();
        if (clientJar.isEmpty()) return gameDirectory.resolve("assets");
        return FileSystems.newFileSystem(clientJar.get()).getPath("assets");
    }

    private Runnable takeTask() {
        try {
            return tasks.take();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private void loadRenderingResources(Path gameDirectory, Services services, Proxy proxy) throws IOException {
        Minecraft minecraft = UnsafeAllocation.withoutConstructor(Minecraft.class);
        Minecraft.instance = minecraft;
        minecraft.options = new Options(minecraft, gameDirectory.toFile());
        minecraft.userPropertiesFuture = CompletableFuture.completedFuture(UserApiService.OFFLINE_PROPERTIES);
        minecraft.services = services;
        // Fabric API adds mods' assets to the pack list in the Minecraft constructor, with a mixin that only applies to a client.
        PackRepository packs = new PackRepository(
            new ClientPackSource(vanillaAssets(gameDirectory), LevelStorageSource.parseValidator(gameDirectory.resolve("allowed_symlinks.txt"))),
            new ModResourcePackCreator(PackType.CLIENT_RESOURCES)
        );
        packs.reload();
        ReloadableResourceManager resources = new ReloadableResourceManager(PackType.CLIENT_RESOURCES);
        minecraft.resourceManager = resources;
        minecraft.textureManager = new TextureManager(resources);
        minecraft.shaderManager = new ShaderManager(minecraft.textureManager, failure -> LOGGER.error("Loading shaders failed", failure));
        minecraft.atlasManager = new AtlasManager(minecraft.textureManager, minecraft.options.mipmapLevels().get());
        SkinTextureDownloader skinDownloader = new SkinTextureDownloader(proxy, minecraft.textureManager, this);
        minecraft.skinManager = new SkinManager(gameDirectory.resolve("assets").resolve("skins"), services, skinDownloader, this);
        minecraft.playerSkinRenderCache = new PlayerSkinRenderCache(minecraft.textureManager, minecraft.skinManager, services.profileResolver());
        minecraft.fontManager = new FontManager(minecraft.textureManager, minecraft.atlasManager, minecraft.playerSkinRenderCache);
        minecraft.font = minecraft.fontManager.createFont();
        minecraft.blockColors = BlockColors.createDefault();
        minecraft.modelManager = new ModelManager(minecraft.blockColors, minecraft.atlasManager, minecraft.playerSkinRenderCache);
        EquipmentAssetManager equipmentAssets = new EquipmentAssetManager();
        BlockModelResolver blockModels = new BlockModelResolver(minecraft.modelManager);
        minecraft.itemModelResolver = new ItemModelResolver(minecraft.modelManager);
        minecraft.palettedTextureManager = new PalettedTextureManager(resources, minecraft.textureManager);
        minecraft.mapTextureManager = new MapTextureManager(minecraft.textureManager);
        minecraft.mapRenderer = new MapRenderer(minecraft.atlasManager, minecraft.mapTextureManager);
        minecraft.entityRenderDispatcher = new EntityRenderDispatcher(
            minecraft.textureManager, blockModels, minecraft.itemModelResolver, minecraft.mapRenderer, minecraft.atlasManager, minecraft.font,
            minecraft.options, minecraft.modelManager.entityModels(), equipmentAssets, minecraft.playerSkinRenderCache, minecraft.palettedTextureManager
        );
        minecraft.blockEntityRenderDispatcher = new BlockEntityRenderDispatcher(
            minecraft.font, minecraft.modelManager.entityModels(), blockModels, minecraft.itemModelResolver, minecraft.entityRenderDispatcher,
            minecraft.atlasManager, minecraft.playerSkinRenderCache
        );
        reload(
            resources, packs,
            minecraft.textureManager, minecraft.shaderManager, minecraft.atlasManager, minecraft.fontManager, new GrassColorReloadListener(),
            new FoliageColorReloadListener(), new DryFoliageColorReloadListener(), minecraft.modelManager, equipmentAssets,
            minecraft.palettedTextureManager, minecraft.entityRenderDispatcher, minecraft.blockEntityRenderDispatcher
        );
        minecraft.gameRenderer = gameRenderer(minecraft);
        minecraft.gui = guiWithVisibleHud();
    }

    // Entity renderers ask the HUD whether it is hidden before showing a name.
    private static Gui guiWithVisibleHud() {
        Gui gui = UnsafeAllocation.withoutConstructor(Gui.class);
        gui.hud = UnsafeAllocation.withoutConstructor(Hud.class);
        return gui;
    }

    // The GameRenderer constructor needs a window, so only the parts that draw a level are filled in.
    private static GameRenderer gameRenderer(Minecraft minecraft) {
        GameRenderer renderer = UnsafeAllocation.withoutConstructor(GameRenderer.class);
        renderer.gameRenderState = new GameRenderState();
        renderer.lightmap = new Lightmap();
        renderer.overlayTexture = new OverlayTexture();
        renderer.lighting = new Lighting();
        renderer.renderBuffers = new RenderBuffers(1);
        renderer.featureRenderDispatcher = new FeatureRenderDispatcher(
            renderer.renderBuffers, minecraft.modelManager, minecraft.atlasManager, minecraft.font, renderer.gameRenderState
        );
        renderer.mainCamera = new Camera();
        OptionsRenderState options = renderer.gameRenderState.optionsRenderState;
        options.glintSpeed = minecraft.options.glintSpeed().get();
        options.glintStrength = minecraft.options.glintStrength().get().floatValue();
        options.cutoutLeaves = minecraft.options.cutoutLeaves().get();
        options.ambientOcclusion = minecraft.options.ambientOcclusion().get();
        options.textBackgroundOpacity = minecraft.options.textBackgroundOpacity().get().floatValue();
        return renderer;
    }

    private void reload(ReloadableResourceManager resources, PackRepository packs, PreparableReloadListener... listeners) {
        for (PreparableReloadListener listener : listeners) resources.registerReloadListener(listener);
        RenderSystem.setupDefaultState();
        ReloadInstance reload = resources.createReload(
            Util.backgroundExecutor(), tasks::add, CompletableFuture.completedFuture(Unit.INSTANCE), packs.openAllSelected()
        );
        while (!reload.done().isDone()) {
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
}
