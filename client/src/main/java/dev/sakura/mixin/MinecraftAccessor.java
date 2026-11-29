package dev.sakura.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Access to private int Minecraft.rightClickDelay (26.3). */
@Mixin(Minecraft.class)
public interface MinecraftAccessor {
	@Accessor("rightClickDelay")
	int sakura$getRightClickDelay();

	@Accessor("rightClickDelay")
	void sakura$setRightClickDelay(int value);
}
