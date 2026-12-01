package com.limelight.nvstream;

public interface NvConnectionListener {
    void stageStarting(String stage);
    void stageComplete(String stage);
    void stageFailed(String stage, int portFlags, int errorCode);
    
    void connectionStarted();
    void connectionTerminated(int errorCode);
    void connectionStatusUpdate(int connectionStatus);
    
    void displayMessage(String message);
    void displayTransientMessage(String message);

    // The launch can't go ahead, for the reason in message. Shown in place of the
    // generic failure for the stageFailed() that follows.
    void launchFailed(String message);

    void rumble(short controllerNumber, short lowFreqMotor, short highFreqMotor);
    void rumbleTriggers(short controllerNumber, short leftTrigger, short rightTrigger);

    void setHdrMode(boolean enabled, byte[] hdrMetadata);

    void setMotionEventState(short controllerNumber, byte motionType, short reportRateHz);

    void setControllerLED(short controllerNumber, byte r, byte g, byte b);

    // One bit per player indicator (bit 0 = player 1 .. bit 3 = player 4)
    void setControllerPlayerLEDs(short controllerNumber, byte solidMask, byte flashingMask);

    // A gamepad connected to the host works the overlay menu: action is one of
    // MoonBridge.LI_REMOTE_MENU_*, with the gamepad's buttons (Moonlight flags) and left stick
    // (up positive) as they are now
    void remoteOverlayMenu(byte action, int buttons, short leftStickX, short leftStickY);
}
