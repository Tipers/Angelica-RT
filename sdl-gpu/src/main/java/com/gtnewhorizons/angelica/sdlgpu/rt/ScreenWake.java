package com.gtnewhorizons.angelica.sdlgpu.rt;

import org.lwjgl.system.APIUtil;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Platform;
import org.lwjgl.system.SharedLibrary;

import java.nio.ByteBuffer;

/**
 * Turns a sleeping screen on before the graphics device is made. Made while the screen is off, NVIDIA's native
 * present keeps a slower way to the screen for the whole run: 0.35 ms a frame on an RTX 3090 at 1440p. The game
 * takes long enough to load for the screen to fall asleep on someone who started it and looked away.
 */
final class ScreenWake {
    private static final int ES_DISPLAY_REQUIRED = 2;
    // a screen can't be off sooner than this after the last key or mouse move
    private static final int SHORTEST_SLEEP_TIMEOUT_MS = 60_000;
    private static final int TIME_TO_LIGHT_UP_MS = 2_000;

    private ScreenWake() {}

    static void wake() {
        if (Platform.get() != Platform.WINDOWS) return;
        try (SharedLibrary kernel32 = APIUtil.apiCreateLibrary("kernel32");
             SharedLibrary user32 = APIUtil.apiCreateLibrary("user32");
             MemoryStack stack = MemoryStack.stackPush()) {
            // LASTINPUTINFO: its own size, then the tick count of the last input
            final ByteBuffer lastInput = stack.calloc(4, 8).putInt(0, 8);
            JNI.callPI(MemoryUtil.memAddress(lastInput), user32.getFunctionAddress("GetLastInputInfo"));
            final int idle = JNI.callI(kernel32.getFunctionAddress("GetTickCount")) - lastInput.getInt(4);
            JNI.callI(ES_DISPLAY_REQUIRED, kernel32.getFunctionAddress("SetThreadExecutionState"));
            if (Integer.compareUnsigned(idle, SHORTEST_SLEEP_TIMEOUT_MS) >= 0) {
                VkRt.LOG.info("No input for {} s: waking the screen before the graphics device is made", Integer.toUnsignedString(idle / 1000));
                Thread.sleep(TIME_TO_LIGHT_UP_MS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Throwable t) {
            VkRt.LOG.warn("Could not wake the screen: {}", t.toString());
        }
    }
}
