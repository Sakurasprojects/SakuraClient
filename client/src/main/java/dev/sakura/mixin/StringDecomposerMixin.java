package dev.sakura.mixin;

import dev.sakura.module.impl.NameChanger;
import net.minecraft.util.StringDecomposer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Name Changer: every string Minecraft lays out or draws passes through these three methods
 * (the other iterateFormatted overloads delegate to the 5-argument one, checked in the 26.3 bytecode).
 */
@Mixin(StringDecomposer.class)
public abstract class StringDecomposerMixin {
	@ModifyVariable(method = "iterate(Ljava/lang/String;Lnet/minecraft/network/chat/Style;Lnet/minecraft/util/FormattedCharSink;)Z",
			at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private static String sakura$nameIterate(String s) {
		return NameChanger.apply(s);
	}

	@ModifyVariable(method = "iterateBackwards(Ljava/lang/String;Lnet/minecraft/network/chat/Style;Lnet/minecraft/util/FormattedCharSink;)Z",
			at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private static String sakura$nameBackwards(String s) {
		return NameChanger.apply(s);
	}

	@ModifyVariable(method = "iterateFormatted(Ljava/lang/String;ILnet/minecraft/network/chat/Style;Lnet/minecraft/network/chat/Style;Lnet/minecraft/util/FormattedCharSink;)Z",
			at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private static String sakura$nameFormatted(String s) {
		return NameChanger.apply(s);
	}
}
