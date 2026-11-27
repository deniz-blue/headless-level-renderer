package blue.deniz.botplayers;

import java.util.List;

public record PlayerState(
    Position position,
    Look look,
    Float health,
    Integer food,
    Experience experience,
    List<Effect> effects,
    List<Slot> inventory,
    Integer selectedSlot,
    OpenContainer openContainer,
    LookedAt lookedAt,
    List<NearbyEntity> nearbyEntities
) {
    public record Position(double x, double y, double z, boolean onGround, String dimension) {
    }

    public record Look(float yaw, float pitch) {
    }

    public record Experience(int level, float progress, int total) {
    }

    public record Effect(String id, int amplifier, int durationTicks) {
    }

    public record Slot(int index, String item, int count) {
    }

    public record OpenContainer(int id, String menu, List<Slot> slots) {
    }

    public record NearbyEntity(int id, String type, double x, double y, double z, double distance) {
    }

    public sealed interface LookedAt {
        record Block(int x, int y, int z, String block, String face) implements LookedAt {
        }

        record Entity(int id, String type, double distance) implements LookedAt {
        }

        record Nothing() implements LookedAt {
        }
    }
}
