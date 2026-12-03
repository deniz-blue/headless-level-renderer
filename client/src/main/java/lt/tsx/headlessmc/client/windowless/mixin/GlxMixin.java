package lt.tsx.headlessmc.client.windowless.mixin;

import com.mojang.blaze3d.platform.GLX;
import java.util.function.LongSupplier;
import net.neoforged.fml.loading.FMLConfig;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GLX.class)
abstract class GlxMixin {
    @Inject(method = "_initGlfw", at = @At("HEAD"))
    private static void initWithoutDisplay(CallbackInfoReturnable<LongSupplier> result) {
        if (FMLConfig.getBoolConfigValue(FMLConfig.ConfigValue.EARLY_WINDOW_CONTROL)) {
            throw new IllegalStateException("the HeadlessMC client has no window: set earlyWindowControl = false in config/fml.toml");
        }
        GLFW.glfwInitHint(GLFW.GLFW_PLATFORM, GLFW.GLFW_PLATFORM_NULL);
    }
}
