package lt.tsx.headlessmc.client;

import com.mojang.logging.LogUtils;
import java.util.List;
import lt.tsx.headlessmc.api.Extension;
import lt.tsx.headlessmc.session.Extensions;
import lt.tsx.headlessmc.session.HandlerRegistry;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod(value = HeadlessMcClient.MOD_ID, dist = Dist.CLIENT)
public final class HeadlessMcClient {
    public static final String MOD_ID = "headlessmc";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static HandlerRegistry handlers;

    public HeadlessMcClient() {
        List<Extension> extensions = Extensions.discover();
        LOGGER.info("HeadlessMC client found extensions {}", extensions.stream().map(extension -> extension.getClass().getSimpleName()).toList());
        handlers = Extensions.register(extensions);
    }

    public static HandlerRegistry handlers() {
        if (handlers == null) throw new IllegalStateException("the headlessmc client mod has not been constructed");
        return handlers;
    }
}
