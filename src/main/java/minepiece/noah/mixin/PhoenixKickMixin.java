package minepiece.noah.mixin;

import minepiece.noah.ability.phoenix.PhoenixAbilities;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vol du phénix : Minecraft expulse un joueur qui « flotte » trop longtemps sans en avoir le droit. Pendant un vol VALIDÉ
 * par le serveur (PhoenixAbilities.isFlying : forme, endurance, vitesse contrôlées), ce compteur est remis à zéro. Aucun
 * « allowFlying » n'est accordé : le vol créatif reste impossible.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class PhoenixKickMixin {
	@Shadow
	public ServerPlayer player;
	@Shadow
	private boolean clientIsFloating;
	@Shadow
	private int aboveGroundTickCount;

	@Inject(method = "handleMovePlayer", at = @At("TAIL"))
	private void minepiece$phoenixFlight(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
		if (this.player != null && (PhoenixAbilities.isFlying(this.player)
				|| minepiece.noah.ability.gomu.gear5.Gear5Movement.allowsFloating(this.player))) {
			this.clientIsFloating = false;
			this.aboveGroundTickCount = 0;
		}
	}
}
