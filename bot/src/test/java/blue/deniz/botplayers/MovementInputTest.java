package blue.deniz.botplayers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MovementInputTest {
    @Test
    void forwardAndStrafeAreClampedToOne() {
        MovementInput input = new MovementInput(5.0F, -3.0F, false, false, false, 0.0F, 0.0F);
        assertEquals(1.0F, input.forward());
        assertEquals(-1.0F, input.strafeLeft());
    }

    @Test
    void withLookKeepsEverythingElse() {
        MovementInput input = new MovementInput(1.0F, 0.5F, true, false, true, 0.0F, 0.0F).withLook(90.0F, 10.0F);
        assertEquals(new MovementInput(1.0F, 0.5F, true, false, true, 90.0F, 10.0F), input);
    }

    @Test
    void looksDifferentOnlyWhenYawOrPitchChange() {
        MovementInput input = MovementInput.STANDING;
        assertFalse(input.looksDifferentFrom(input.withLook(0.0F, 0.0F)));
        assertTrue(input.looksDifferentFrom(input.withLook(1.0F, 0.0F)));
        assertTrue(input.looksDifferentFrom(input.withLook(0.0F, 1.0F)));
    }
}
