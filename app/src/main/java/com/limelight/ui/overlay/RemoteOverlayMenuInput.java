package com.limelight.ui.overlay;

import com.limelight.nvstream.input.ControllerPacket;

/**
 * Turns the states of a gamepad connected to the host into overlay menu presses, as the PC
 * client does: only buttons that go down count, and the left stick moves the selection once
 * per push (pushed far enough one way, then back near the middle before the next).
 */
public class RemoteOverlayMenuInput {
    // A push counts past this, and the next can come once the stick is back inside the smaller one
    private static final int STICK_PUSH = 20000;
    private static final int STICK_RELEASE = 10000;

    private int buttons;
    private int stickDirection;

    /**
     * The menu just opened with the gamepad in this state: what's already held isn't a press,
     * and a stick already pushed has to come back first.
     */
    public void start(int buttons, short x, short y) {
        this.buttons = buttons;
        this.stickDirection = stickDirection(x, y, 0);
    }

    /** The menu closed: start from a released gamepad next time. */
    public void reset() {
        buttons = 0;
        stickDirection = 0;
    }

    /**
     * The gamepad's new state.
     *
     * @return The Moonlight button flags pressed since the last state, with the stick's push
     *         as a D-pad flag.
     */
    public int pressed(int newButtons, short x, short y) {
        int pressed = newButtons & ~buttons;
        buttons = newButtons;

        int direction = stickDirection(x, y, stickDirection);
        if (direction != stickDirection) {
            stickDirection = direction;
            pressed |= direction;
        }
        return pressed;
    }

    /** The D-pad flag for the stick's position (up positive), given the one before. */
    static int stickDirection(short x, short y, int previous) {
        int absX = Math.abs((int) x);
        int absY = Math.abs((int) y);
        int furthest = Math.max(absX, absY);

        if (furthest < STICK_RELEASE) {
            return 0;
        }
        if (previous != 0) {
            return previous;
        }
        if (furthest < STICK_PUSH) {
            return 0;
        }
        if (absX >= absY) {
            return x > 0 ? ControllerPacket.RIGHT_FLAG : ControllerPacket.LEFT_FLAG;
        }
        return y > 0 ? ControllerPacket.UP_FLAG : ControllerPacket.DOWN_FLAG;
    }
}
