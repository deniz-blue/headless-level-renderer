package blue.deniz.headlessrenderer.server.mcp;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

public final class TickWaits {
    private final List<Wait> waits = new ArrayList<>();

    private static final class Wait {
        private final BooleanSupplier finished;
        private final CompletableFuture<Void> done = new CompletableFuture<>();
        private int tickEndsLeft;

        Wait(int tickEnds, BooleanSupplier finished) {
            this.tickEndsLeft = tickEnds;
            this.finished = finished;
        }

        boolean completeIfFinished() {
            tickEndsLeft--;
            if (tickEndsLeft > 0 || !finished.getAsBoolean()) return false;
            done.complete(null);
            return true;
        }
    }

    CompletableFuture<Void> untilTickEnd(int minimumTickEnds, BooleanSupplier finished) {
        Wait wait = new Wait(minimumTickEnds, finished);
        waits.add(wait);
        return wait.done;
    }

    public void tickEnded() {
        waits.removeIf(Wait::completeIfFinished);
    }
}
