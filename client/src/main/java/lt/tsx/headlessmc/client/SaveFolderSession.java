package lt.tsx.headlessmc.client;

import com.mojang.logging.LogUtils;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import lt.tsx.headlessmc.api.Event;
import lt.tsx.headlessmc.render.SaveFolderLevel;
import lt.tsx.headlessmc.session.HandledSession;
import lt.tsx.headlessmc.session.HandlerRegistry;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

public final class SaveFolderSession extends HandledSession {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final SaveFolderLevel level;

    public SaveFolderSession(Path saveFolder, HandlerRegistry handlers) {
        super(saveFolder.getFileName().toString(), handlers);
        this.level = new SaveFolderLevel(saveFolder);
    }

    @Override
    protected Set<Class<?>> unwrapTypes() {
        return Set.of(SaveFolderLevel.class);
    }

    @Override
    protected Executor gameThread() {
        return Minecraft.getInstance();
    }

    @Override
    protected boolean onGameThread() {
        return Minecraft.getInstance().isSameThread();
    }

    @Override
    protected void listenerFailed(Event event, Throwable failure) {
        LOGGER.error("{} listener failed on {}", name(), event, failure);
    }

    @Override
    public <T> Optional<T> unwrap(Class<T> type) {
        return type.isInstance(level) ? Optional.of(type.cast(level)) : Optional.empty();
    }
}
