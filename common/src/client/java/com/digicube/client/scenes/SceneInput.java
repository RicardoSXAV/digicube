package com.digicube.client.scenes;

import com.digicube.mixin.MouseHandlerAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWCharCallback;
import org.lwjgl.glfw.GLFWCursorPosCallback;
import org.lwjgl.glfw.GLFWKeyCallback;
import org.lwjgl.glfw.GLFWMouseButtonCallback;

/**
 * Input a scene's stage gives as a player would: keys, typed text and clicks go into the callbacks vanilla set on the
 * game window, so they pass through {@code KeyboardHandler} and {@code MouseHandler} and every hook a loader or the mod
 * has there (Create World's Enter guard is one). On the client thread vanilla runs them at once, so what they do is
 * done when the call returns. The window keeps its callbacks: each is read off it and put straight back.
 */
public final class SceneInput {

    private SceneInput() {}

    /** Presses and releases {@code key} (a {@code GLFW.GLFW_KEY_*} code) with no modifier. */
    public static void key(Minecraft minecraft, int key) {
        long window = minecraft.getWindow().handle();
        GLFWKeyCallback callback = GLFW.glfwSetKeyCallback(window, null);
        GLFW.glfwSetKeyCallback(window, callback);
        if (callback == null) throw new IllegalStateException("the game window has no key callback");
        int scancode = GLFW.glfwGetKeyScancode(key);
        callback.invoke(window, key, scancode, GLFW.GLFW_PRESS, 0);
        callback.invoke(window, key, scancode, GLFW.GLFW_RELEASE, 0);
    }

    /** Presses and releases a mouse button through the window callback without moving the pointer. */
    public static void mouseButton(Minecraft minecraft, int button) {
        long window = minecraft.getWindow().handle();
        GLFWMouseButtonCallback callback = GLFW.glfwSetMouseButtonCallback(window, null);
        GLFW.glfwSetMouseButtonCallback(window, callback);
        if (callback == null) throw new IllegalStateException("the game window has no mouse button callback");
        callback.invoke(window, button, GLFW.GLFW_PRESS, 0);
        callback.invoke(window, button, GLFW.GLFW_RELEASE, 0);
    }

    /** Types {@code text} into whatever has the focus, one character at a time. */
    public static void type(Minecraft minecraft, String text) {
        long window = minecraft.getWindow().handle();
        GLFWCharCallback callback = GLFW.glfwSetCharCallback(window, null);
        GLFW.glfwSetCharCallback(window, callback);
        if (callback == null) throw new IllegalStateException("the game window has no character callback");
        text.codePoints().forEach(codepoint -> callback.invoke(window, codepoint));
    }

    /** Clicks the middle of {@code widget} with the left button. */
    public static void click(Minecraft minecraft, AbstractWidget widget) {
        click(minecraft, widget.getX() + widget.getWidth() / 2, widget.getY() + widget.getHeight() / 2);
    }

    /**
     * Clicks the left button with the pointer on the GUI pixel ({@code guiX}, {@code guiY}), then puts the pointer back
     * where it was.
     */
    public static void click(Minecraft minecraft, int guiX, int guiY) {
        long window = minecraft.getWindow().handle();
        GLFWMouseButtonCallback callback = GLFW.glfwSetMouseButtonCallback(window, null);
        GLFW.glfwSetMouseButtonCallback(window, callback);
        if (callback == null) throw new IllegalStateException("the game window has no mouse button callback");
        double x = minecraft.mouseHandler.xpos();
        double y = minecraft.mouseHandler.ypos();
        SceneFrame.pointAt(minecraft, guiX, guiY);
        try {
            callback.invoke(window, GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_PRESS, 0);
            callback.invoke(window, GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_RELEASE, 0);
        } finally {
            MouseHandlerAccessor pointer = (MouseHandlerAccessor) minecraft.mouseHandler;
            pointer.digicube$setXpos(x);
            pointer.digicube$setYpos(y);
        }
    }

    /** Drags through vanilla callbacks and their movement drain while the button is held, then restores the pointer. */
    public static void drag(Minecraft minecraft, int fromX, int fromY, int toX, int toY) {
        ClientScenes.requirePresentationThread();
        if (!minecraft.isWindowActive() || minecraft.gui.screen() == null || minecraft.gui.overlay() != null
                || minecraft.mouseHandler.isMouseGrabbed())
            throw new IllegalStateException("a scene drag requires an active screen and an ungrabbed pointer");
        long window = minecraft.getWindow().handle();
        GLFWMouseButtonCallback button = GLFW.glfwSetMouseButtonCallback(window, null);
        GLFW.glfwSetMouseButtonCallback(window, button);
        GLFWCursorPosCallback cursor = GLFW.glfwSetCursorPosCallback(window, null);
        GLFW.glfwSetCursorPosCallback(window, cursor);
        if (button == null || cursor == null) throw new IllegalStateException("the game window has no mouse callbacks");
        double x = minecraft.mouseHandler.xpos(), y = minecraft.mouseHandler.ypos();
        try {
            // Finish earlier motion at its actual position before parking the pointer for this gesture.
            minecraft.mouseHandler.handleAccumulatedMovement();
            SceneFrame.pointAt(minecraft, fromX, fromY);
            // The first cursor event may only establish its position and consume first-move suppression.
            cursor.invoke(window, minecraft.mouseHandler.xpos(), minecraft.mouseHandler.ypos());
            try {
                button.invoke(window, GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_PRESS, 0);
                var frame = minecraft.getWindow();
                cursor.invoke(window, (toX + 0.5) * frame.getScreenWidth() / frame.getGuiScaledWidth(),
                        (toY + 0.5) * frame.getScreenHeight() / frame.getGuiScaledHeight());
                // Cursor callbacks accumulate deltas; vanilla dispatches the drag only while the button is held.
                minecraft.mouseHandler.handleAccumulatedMovement();
            } finally {
                button.invoke(window, GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_RELEASE, 0);
            }
        } finally {
            MouseHandlerAccessor pointer = (MouseHandlerAccessor) minecraft.mouseHandler;
            pointer.digicube$setXpos(x);
            pointer.digicube$setYpos(y);
        }
    }
}
