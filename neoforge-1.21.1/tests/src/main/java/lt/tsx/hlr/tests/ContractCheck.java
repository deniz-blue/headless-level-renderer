package lt.tsx.hlr.tests;

import java.util.concurrent.CompletableFuture;
import lt.tsx.hlr.api.CameraPose;
import net.minecraft.world.level.Level;

public record ContractCheck(String name, Body body) {
    @FunctionalInterface
    public interface Body {
        CompletableFuture<Void> run(Level level, CameraPose eyes);
    }
}
