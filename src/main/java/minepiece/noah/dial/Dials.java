package minepiece.noah.dial;

import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.Race;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Lecture et écriture des données d'un Dial (dans l'objet), communes au serveur et au client. */
public final class Dials {
	private Dials() {}

	/** Temps de jeu pour les infobulles (le client le remplace par celui de son monde ; 0 = inconnu). */
	public static java.util.function.LongSupplier clock = () -> 0L;

	public static DialType type(ItemStack s) {
		return s != null && s.getItem() instanceof DialItem d ? d.type : null;
	}

	public static DialData data(ItemStack s) {
		return s.getOrDefault(DialComponents.DIAL, DialData.EMPTY);
	}

	public static void set(ItemStack s, DialData d) {
		s.set(DialComponents.DIAL, d);
	}

	/** Remplissage 0..1 (Tone : durée enregistrée ; Vision : prises de vue dans l'album). */
	public static float fill(ItemStack s) {
		DialType t = type(s);
		if (t == null) {
			return 0.0F;
		}
		if (t == DialType.TONE) {
			DialRecords.Tone tone = s.getOrDefault(DialComponents.TONE, DialRecords.Tone.EMPTY);
			return Math.min(1.0F, tone.length() / (float) DialRules.TONE_MAX_TICKS);
		}
		if (t == DialType.VISION) {
			return s.getOrDefault(DialComponents.VISION, DialRecords.Vision.EMPTY).shots().size() / (float) t.capacity;
		}
		return Math.min(1.0F, data(s).energy() / t.capacity);
	}

	public static float energy(ItemStack s) {
		return data(s).energy();
	}

	/** Ajoute de l'énergie (bornée à la capacité) ; renvoie ce qui a vraiment été ajouté. */
	public static float add(ItemStack s, float amount) {
		DialType t = type(s);
		if (t == null || amount <= 0.0F) {
			return 0.0F;
		}
		DialData d = data(s);
		float e = Math.min(t.capacity, d.energy() + amount);
		float added = e - d.energy();
		if (added > 0.0F) {
			set(s, d.withEnergy(e));
		}
		return added;
	}

	/** Retire de l'énergie ; renvoie ce qui a vraiment été retiré. */
	public static float take(ItemStack s, float amount) {
		DialData d = data(s);
		float e = Math.max(0.0F, d.energy() - amount);
		float taken = d.energy() - e;
		if (taken > 0.0F) {
			set(s, d.withEnergy(e));
		}
		return taken;
	}

	/** Ticks de recharge restants (0 = prêt). */
	public static long cooldownLeft(ItemStack s, long now) {
		return Math.max(0L, data(s).cooldownUntil() - now);
	}

	public static boolean isFull(ItemStack s) {
		DialType t = type(s);
		return t != null && data(s).energy() >= t.capacity - 1.0E-3F;
	}

	/** État visuel : vide, en charge, chargé ou en train de relâcher. */
	public enum State {
		EMPTY, CHARGING, CHARGED, RELEASING;

		public String key() {
			return "dial.minepiece.state." + name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	public static State state(ItemStack s, long now) {
		DialType t = type(s);
		DialData d = data(s);
		int act = d.actionAt(now);
		if (act == DialData.ACT_RELEASE || act == DialData.ACT_CHANNEL || act == DialData.ACT_PLAY) {
			return State.RELEASING;
		}
		if (act == DialData.ACT_ABSORB || act == DialData.ACT_RECORD) {
			return State.CHARGING;
		}
		float f = fill(s);
		if (t != null && t == DialType.LAMP && d.mode() > 0 && d.energy() > 0) {
			return State.RELEASING;
		}
		return f <= 0.001F ? State.EMPTY : f >= 0.999F ? State.CHARGED : State.CHARGING;
	}

	/** Le joueur est un Skypiéen (bonus de recharge de 10 % sur les Dials non offensifs). */
	public static boolean skypiean(Player p) {
		PlayerProfile prof = p.getAttached(ModAttachments.PROFILE);
		return prof != null && prof.race() == Race.SKYPIEAN;
	}

	/** Facteur de recharge passive pour ce joueur et ce Dial. */
	public static float rechargeFactor(Player p, DialType t) {
		return !t.offensive() && skypiean(p) ? DialRules.SKYPIEAN_BONUS : 1.0F;
	}

	/** Les données d'un Dial équipé ont changé : le renvoyer aux clients (les mains se synchronisent seules). */
	public static void changed(Player p, DialSource src) {
		if (src.isSlot()) {
			DialGear.resync(p);
		}
	}

	/** Usure : la coquille se brise quand elle a servi DialType.durability fois. */
	public static void wear(ServerPlayer p, ItemStack s, DialSource src, int n) {
		DialType t = type(s);
		if (t == null || p.isCreative()) {
			return;
		}
		DialData d = data(s);
		int w = d.wear() + n;
		if (w >= t.durability) {
			ServerLevel level = (ServerLevel) p.level();
			level.playSound(null, p.getX(), p.getY() + 1.0, p.getZ(), DialSounds.SHELL_BREAK, SoundSource.PLAYERS, 1.0F, 1.0F);
			level.sendParticles(new net.minecraft.core.particles.ItemParticleOption(net.minecraft.core.particles.ParticleTypes.ITEM,
					net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(s)), p.getX(), p.getY() + 1.2, p.getZ(), 16, 0.2, 0.2, 0.2, 0.08);
			p.sendSystemMessage(Component.translatable("message.minepiece.dial.broken", s.getHoverName()), true);
			s.shrink(1);
			if (src.isSlot()) {
				DialGear.setSlots(p, DialGear.slots(p).with(src.slot(), ItemStack.EMPTY));
			}
			return;
		}
		set(s, d.withWear(w));
	}
}
