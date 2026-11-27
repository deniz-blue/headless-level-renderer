package blue.deniz.botplayers;

public record MovementInput(float forward, float strafeLeft, boolean jump, boolean sneak, boolean sprint, float yaw, float pitch) {
    public static final MovementInput STANDING = new MovementInput(0.0F, 0.0F, false, false, false, 0.0F, 0.0F);

    public MovementInput {
        forward = Math.max(-1.0F, Math.min(1.0F, forward));
        strafeLeft = Math.max(-1.0F, Math.min(1.0F, strafeLeft));
    }

    public MovementInput withLook(float newYaw, float newPitch) {
        return new MovementInput(forward, strafeLeft, jump, sneak, sprint, newYaw, newPitch);
    }

    public boolean looksDifferentFrom(MovementInput other) {
        return yaw != other.yaw || pitch != other.pitch;
    }
}
