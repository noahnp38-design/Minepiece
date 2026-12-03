package minepiece.noah.client.gomu.gear2;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;

/**
 * Souffle de vapeur continu d'un joueur en Gear Second (sifflement en boucle qui suit le joueur) : monte pendant le
 * passage, léger ensuite, s'éteint en douceur à la désactivation.
 */
public class GearSteamSound extends AbstractTickableSoundInstance {
	private final Player player;
	private float target;
	private boolean ending;

	GearSteamSound(Player player) {
		super(SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, RandomSource.create());
		this.player = player;
		this.looping = true;
		this.delay = 0;
		this.volume = 0.001F;
		this.pitch = 1.75F;
		this.x = player.getX();
		this.y = player.getY() + 1.0;
		this.z = player.getZ();
	}

	/** Volume voulu (0..1), atteint en douceur. */
	void target(float volume) {
		this.target = volume;
		this.ending = false;
	}

	/** Fin : le souffle s'éteint en douceur, puis le son s'arrête. */
	void end() {
		this.target = 0;
		this.ending = true;
	}

	@Override
	public void tick() {
		if (this.player.isRemoved()) {
			this.stop();
			return;
		}
		this.x = this.player.getX();
		this.y = this.player.getY() + 1.0;
		this.z = this.player.getZ();
		this.volume += (this.target - this.volume) * 0.15F;
		this.pitch = 1.7F + 0.15F * this.volume;
		if (this.ending && this.volume < 0.004F) {
			this.stop();
		}
	}

	@Override
	public boolean canStartSilent() {
		return true;
	}
}
