package com.example.goldencursor;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

/** Golden trail and click flash, drawn in real screen pixels for smoothness. */
public final class Effects {
    private static final int POINTS = 32;
    private static final long TRAIL_NANOS = 180_000_000L;
    private static final long FLASH_NANOS = 280_000_000L;

    // Ring buffer of recent mouse positions (no allocation per frame)
    private static final float[] xs = new float[POINTS];
    private static final float[] ys = new float[POINTS];
    private static final long[] times = new long[POINTS];
    private static int head;
    private static int count;

    private static long flashStart;
    private static boolean flashPending;

    private static boolean inGame;
    private static int lastSlot = -1;
    private static int lastItems = -1;

    private static final long PRESS_NANOS = 160_000_000L;
    private static final long RING_NANOS = 300_000_000L;
    private static final Identifier GLOW = new Identifier("goldencursor", "glow.png");
    private static final Identifier RING = new Identifier("goldencursor", "ring.png");
    private static final Identifier HAND = new Identifier("goldencursor", "hand.png");

    // One ring and one animation at a time: a new click restarts them
    private static long pressStart;
    private static boolean ringPending;
    private static long ringStart;
    private static float ringX;
    private static float ringY;
    private static boolean handCursor;

    private Effects() {
    }

    public static void flash() {
        flashPending = true;
    }

    /** Called for every mouse button press, even very short taps. */
    public static void press() {
        pressStart = System.nanoTime();
        ringPending = true;
    }

    /** 0 = normal size, 1 = smallest. Goes smoothly down and back up. */
    public static float pressAmount() {
        long age = System.nanoTime() - pressStart;
        if (pressStart == 0L || age >= PRESS_NANOS) return 0.0F;
        return (float) Math.sin(Math.PI * age / PRESS_NANOS);
    }

    public static void clear() {
        ringStart = 0L;
        ringPending = false;
        count = 0;
        flashStart = 0L;
        flashPending = false;
        lastSlot = -1;
        lastItems = -1;
    }

    /** In menus: the trail follows the mouse. */
    public static void render(MinecraftClient client, double guiX, double guiY, boolean hand) {
        if (inGame) {
            // Keep a click that happened in the same frame the screen opened
            boolean clicked = ringPending;
            clear();
            ringPending = clicked;
            inGame = false;
        }
        handCursor = hand;
        float scale = (float) client.getWindow().getScaleFactor();
        draw(scale, (float) guiX * scale, (float) guiY * scale, 0.0F, 0.0F);
    }

    /** While playing: the trail comes out of the crosshair when the camera turns. */
    public static void renderInGame(MinecraftClient client) {
        if (client.player == null || client.options.hudHidden) {
            clear();
            return;
        }
        if (!inGame) {
            boolean clicked = ringPending;
            clear();
            ringPending = clicked;
            inGame = true;
        }

        // Flash when the selected slot changes or the player gains items
        int slot = client.player.inventory.selectedSlot;
        int items = 0;
        for (int i = 0; i < client.player.inventory.main.size(); i++) {
            items += client.player.inventory.main.get(i).getCount();
        }
        if ((lastSlot >= 0 && slot != lastSlot) || (lastItems >= 0 && items > lastItems)) {
            flash();
        }
        lastSlot = slot;
        lastItems = items;

        float scale = (float) client.getWindow().getScaleFactor();
        float perDegree = scale * 2.0F;
        float x = client.player.yaw * perDegree;
        float y = client.player.pitch * perDegree;
        float centerX = client.getWindow().getScaledWidth() * scale / 2.0F;
        float centerY = client.getWindow().getScaledHeight() * scale / 2.0F;
        draw(scale, x, y, centerX - x, centerY - y);
    }

    /** x, y: current trail head. offsetX, offsetY: added when drawing. */
    private static void draw(float scale, float x, float y, float offsetX, float offsetY) {
        long now = System.nanoTime();

        head = (head + 1) % POINTS;
        xs[head] = x;
        ys[head] = y;
        times[head] = now;
        if (count < POINTS) count++;

        MatrixStack matrices = new MatrixStack();
        matrices.scale(1.0F / scale, 1.0F / scale, 1.0F);
        matrices.translate(0.0, 0.0, 600.0); // above inventory items and tooltips

        drawCursorEffects(client(), matrices, x + offsetX, y + offsetY, now, scale);

        matrices.translate(offsetX, offsetY, 0.0);
        drawTrail(matrices, now, scale);

        if (flashPending) {
            flashPending = false;
            flashStart = now;
        }
        if (flashStart != 0L) drawFlash(matrices, x, y, now, scale);
    }

    private static MinecraftClient client() {
        return MinecraftClient.getInstance();
    }

    /** Glow, click ring and (while playing) the golden hand. One draw call each. */
    private static void drawCursorEffects(MinecraftClient client, MatrixStack matrices,
                                          float x, float y, long now, float scale) {
        // In menus the system cursor is drawn on top; these are the centres of its two shapes
        float glowX = x + (inGame ? 14.0F : handCursor ? 3.0F : 7.0F);
        float glowY = y + (inGame ? 24.0F : handCursor ? 14.0F : 10.0F);
        image(client, matrices, GLOW, glowX, glowY, 48, 1.0F);

        if (ringPending) {
            ringPending = false;
            ringStart = now;
            ringX = x;
            ringY = y;
        }
        if (ringStart != 0L) {
            float t = (now - ringStart) / (float) RING_NANOS;
            if (t >= 1.0F) {
                ringStart = 0L;
            } else {
                float fade = 1.0F - t;
                int size = Math.round(scale * (6.0F + 14.0F * (1.0F - fade * fade)));
                image(client, matrices, RING, ringX, ringY, size, 0.85F * fade);
            }
        }

        if (inGame) {
            // Finger tip sits just below and right of the crosshair so aiming stays clear
            float shrink = 1.0F - 0.16F * pressAmount();
            matrices.push();
            matrices.translate(x + 12.0F, y + 12.0F, 0.0);
            matrices.scale(shrink, shrink, 1.0F);
            prepare(client, HAND, 0.9F);
            DrawableHelper.drawTexture(matrices, -12, 0, 0.0F, 0.0F, 32, 32, 32, 32);
            finish();
            matrices.pop();
        }
    }

    private static void image(MinecraftClient client, MatrixStack matrices, Identifier id,
                              float centerX, float centerY, int size, float alpha) {
        prepare(client, id, alpha);
        DrawableHelper.drawTexture(matrices, Math.round(centerX - size / 2.0F), Math.round(centerY - size / 2.0F),
                0.0F, 0.0F, size, size, size, size);
        finish();
    }

    private static void prepare(MinecraftClient client, Identifier id, float alpha) {
        client.getTextureManager().bindTexture(id);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableAlphaTest(); // otherwise faint pixels are cut off
        RenderSystem.color4f(1.0F, 1.0F, 1.0F, alpha);
    }

    private static void finish() {
        RenderSystem.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.enableAlphaTest();
    }

    private static void drawTrail(MatrixStack matrices, long now, float scale) {
        int budget = 60; // most squares drawn in one frame
        for (int i = 0; i < count - 1 && budget > 0; i++) {
            int a = (head - i + POINTS) % POINTS;
            int b = (a - 1 + POINTS) % POINTS;
            if (now - times[a] >= TRAIL_NANOS) break;

            float dx = xs[b] - xs[a];
            float dy = ys[b] - ys[a];
            float length = (float) Math.sqrt(dx * dx + dy * dy);
            if (length < 1.0F) continue;
            if (inGame && length > 40.0F * scale) break;

            int steps = Math.min(budget, (int) Math.ceil(length / scale));
            for (int s = 0; s < steps; s++) {
                float t = (s + 0.5F) / steps;
                float age = (now - (times[a] + (long) ((times[b] - times[a]) * t))) / (float) TRAIL_NANOS;
                float life = 1.0F - age;
                if (life <= 0.0F) break;
                int size = Math.max(1, Math.round(scale * 1.6F * life));
                square(matrices, xs[a] + dx * t, ys[a] + dy * t, size, (int) (150 * life), 0xFFC52E);
            }
            budget -= steps;
        }
    }

    private static void drawFlash(MatrixStack matrices, float x, float y, long now, float scale) {
        float t = (now - flashStart) / (float) FLASH_NANOS;
        if (t >= 1.0F) {
            flashStart = 0L;
            return;
        }
        float fade = 1.0F - t;
        float radius = scale * (3.0F + 7.0F * (1.0F - fade * fade));
        int size = Math.max(1, Math.round(scale * 2.0F * fade));
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4.0;
            square(matrices, x + (float) Math.cos(angle) * radius, y + (float) Math.sin(angle) * radius,
                    size, (int) (230 * fade), 0xFFE066);
        }
    }

    private static void square(MatrixStack matrices, float x, float y, int size, int alpha, int rgb) {
        if (alpha <= 4) return;
        int left = Math.round(x - size / 2.0F);
        int top = Math.round(y - size / 2.0F);
        DrawableHelper.fill(matrices, left, top, left + size, top + size, (alpha << 24) | rgb);
    }
}
