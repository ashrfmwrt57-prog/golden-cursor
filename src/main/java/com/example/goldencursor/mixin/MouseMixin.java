package com.example.goldencursor.mixin;

import com.example.goldencursor.Effects;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mouse.class)
public class MouseMixin {
    // Only watches the click; the game handles it as usual
    @Inject(method = "onMouseButton", at = @At("HEAD"))
    private void goldencursor$press(long window, int button, int action, int mods, CallbackInfo ci) {
        if (action == 1) {
            Effects.press();
        }
    }
}
