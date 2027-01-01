package com.example.goldencursor;

import com.example.goldencursor.mixin.HandledScreenAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.ParentElement;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.EntryListWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.util.Window;
import net.minecraft.screen.slot.Slot;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWImage;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;

public final class CursorManager {
    // Index 0 is the normal size; 1 and 2 are slightly smaller, for the click animation
    private static final float[] SIZES = {1.0F, 0.92F, 0.84F};
    private static final long[] arrow = new long[SIZES.length];
    private static final long[] hand = new long[SIZES.length];
    private static long current;
    private static boolean loaded;

    private CursorManager() {
    }

    /** Called every frame, after the screen is drawn. */
    public static void update() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!loaded) {
            loaded = true;
            load("arrow.png", 0, 0, arrow);
            load("hand.png", 12, 0, hand);
        }

        boolean overButton = false;
        if (client.currentScreen != null && client.overlay == null) {
            Window window = client.getWindow();
            double x = client.mouse.getX() * window.getScaledWidth() / window.getWidth();
            double y = client.mouse.getY() * window.getScaledHeight() / window.getHeight();
            overButton = isOverButton(client.currentScreen, x, y);
            overButton |= isOverItem(client);
            Effects.render(client, x, y, overButton);
        } else if (client.currentScreen == null && client.overlay == null) {
            Effects.renderInGame(client);
        } else {
            Effects.clear();
        }

        int level = Math.round(Effects.pressAmount() * (SIZES.length - 1));
        long wanted = overButton ? hand[level] : arrow[level];
        if (wanted != current) {
            GLFW.glfwSetCursor(client.getWindow().getHandle(), wanted);
            current = wanted;
        }
    }

    /** Hand over an item in a slot (including the crafting result) or while carrying one. */
    private static boolean isOverItem(MinecraftClient client) {
        if (!(client.currentScreen instanceof HandledScreen) || client.player == null) return false;
        if (!client.player.inventory.getCursorStack().isEmpty()) return true;
        Slot slot = ((HandledScreenAccessor) client.currentScreen).goldencursor$getFocusedSlot();
        return slot != null && slot.hasStack();
    }

    private static boolean isOverButton(ParentElement parent, double x, double y) {
        for (Element child : parent.children()) {
            if (child instanceof ClickableWidget) {
                // isMouseOver is false for hidden or disabled buttons
                if (!(child instanceof TextFieldWidget) && child.isMouseOver(x, y)) {
                    return true;
                }
            } else if (child instanceof ParentElement) {
                // Ignore buttons scrolled outside their list
                if (child instanceof EntryListWidget && !child.isMouseOver(x, y)) {
                    continue;
                }
                if (isOverButton((ParentElement) child, x, y)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static void close() {
        GLFW.glfwSetCursor(MinecraftClient.getInstance().getWindow().getHandle(), 0L);
        destroy(arrow);
        destroy(hand);
        current = 0L;
    }

    private static void destroy(long[] cursors) {
        for (int i = 0; i < cursors.length; i++) {
            if (cursors[i] != 0L) GLFW.glfwDestroyCursor(cursors[i]);
            cursors[i] = 0L;
        }
    }

    /** Leaves 0 (default cursor) in the array if the image cannot be loaded. */
    private static void load(String name, int hotX, int hotY, long[] cursors) {
        ByteBuffer file = null;
        ByteBuffer pixels = null;
        try (InputStream in = CursorManager.class.getResourceAsStream("/assets/goldencursor/" + name);
             MemoryStack stack = MemoryStack.stackPush()) {
            if (in == null) throw new IOException("missing resource");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            for (int n; (n = in.read(chunk)) != -1; ) out.write(chunk, 0, n);

            file = MemoryUtil.memAlloc(out.size());
            file.put(out.toByteArray()).flip();

            IntBuffer width = stack.mallocInt(1);
            IntBuffer height = stack.mallocInt(1);
            IntBuffer channels = stack.mallocInt(1);
            pixels = STBImage.stbi_load_from_memory(file, width, height, channels, 4);
            if (pixels == null) throw new IOException(STBImage.stbi_failure_reason());

            for (int i = 0; i < SIZES.length; i++) {
                cursors[i] = create(stack, pixels, width.get(0), height.get(0), hotX, hotY, SIZES[i]);
            }
        } catch (IOException e) {
            System.err.println("[Golden Cursor] Could not load " + name + ": " + e.getMessage());
        } finally {
            if (pixels != null) STBImage.stbi_image_free(pixels);
            if (file != null) MemoryUtil.memFree(file);
        }
    }

    /** Builds a cursor shrunk towards its hot spot, so the click point never moves. */
    private static long create(MemoryStack stack, ByteBuffer source, int width, int height,
                               int hotX, int hotY, float size) {
        ByteBuffer scaled = MemoryUtil.memAlloc(width * height * 4);
        try {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int sx = Math.round(hotX + (x - hotX) / size);
                    int sy = Math.round(hotY + (y - hotY) / size);
                    boolean inside = sx >= 0 && sx < width && sy >= 0 && sy < height;
                    for (int c = 0; c < 4; c++) {
                        scaled.put((y * width + x) * 4 + c, inside ? source.get((sy * width + sx) * 4 + c) : (byte) 0);
                    }
                }
            }
            GLFWImage image = GLFWImage.mallocStack(stack);
            image.set(width, height, scaled);
            return GLFW.glfwCreateCursor(image, hotX, hotY);
        } finally {
            MemoryUtil.memFree(scaled);
        }
    }
}
