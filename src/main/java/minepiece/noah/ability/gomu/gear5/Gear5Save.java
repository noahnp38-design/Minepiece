package minepiece.noah.ability.gomu.gear5;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * Progression du Gear 5, sauvegardée avec le joueur et gardée à la mort (l'éveil est définitif). Séparée des minuteurs de
 * la transformation : l'éveil et la résurrection unique ne se confondent jamais avec l'activation, la recharge ou
 * l'épuisement. Les fins de recharge sont des ticks de jeu (temps du monde, commun à toutes les dimensions).
 *
 * @param awakened   fruit éveillé : le Gear 5 est accessible par la transformation (B)
 * @param reviveUsed la résurrection unique du premier éveil est consommée (jamais rendue, même après une reconnexion)
 * @param cooldownEnd fin de la recharge de la transformation
 * @param exhaustEnd fin de l'épuisement (pas de transformation avant)
 * @param abilityCd  fins des recharges de Gigant, Kaminari, Dawn Gatling, Bajrang Gun
 */
public record Gear5Save(boolean awakened, boolean reviveUsed, long cooldownEnd, long exhaustEnd,
		long gigantCd, long kaminariCd, long gatlingCd, long bajrangCd) {
	public static final Gear5Save EMPTY = new Gear5Save(false, false, 0L, 0L, 0L, 0L, 0L, 0L);

	public static final Codec<Gear5Save> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.optionalFieldOf("awakened", false).forGetter(Gear5Save::awakened),
			Codec.BOOL.optionalFieldOf("revive_used", false).forGetter(Gear5Save::reviveUsed),
			Codec.LONG.optionalFieldOf("cooldown_end", 0L).forGetter(Gear5Save::cooldownEnd),
			Codec.LONG.optionalFieldOf("exhaust_end", 0L).forGetter(Gear5Save::exhaustEnd),
			Codec.LONG.optionalFieldOf("gigant_cd", 0L).forGetter(Gear5Save::gigantCd),
			Codec.LONG.optionalFieldOf("kaminari_cd", 0L).forGetter(Gear5Save::kaminariCd),
			Codec.LONG.optionalFieldOf("gatling_cd", 0L).forGetter(Gear5Save::gatlingCd),
			Codec.LONG.optionalFieldOf("bajrang_cd", 0L).forGetter(Gear5Save::bajrangCd)
	).apply(i, Gear5Save::new));

	public static final StreamCodec<ByteBuf, Gear5Save> STREAM_CODEC = StreamCodec.of((buf, s) -> {
		buf.writeByte((s.awakened ? 1 : 0) | (s.reviveUsed ? 2 : 0));
		buf.writeLong(s.cooldownEnd);
		buf.writeLong(s.exhaustEnd);
		buf.writeLong(s.gigantCd);
		buf.writeLong(s.kaminariCd);
		buf.writeLong(s.gatlingCd);
		buf.writeLong(s.bajrangCd);
	}, buf -> {
		int flags = buf.readByte();
		return new Gear5Save((flags & 1) != 0, (flags & 2) != 0, buf.readLong(), buf.readLong(), buf.readLong(), buf.readLong(),
				buf.readLong(), buf.readLong());
	});

	public long abilityCd(int slot) {
		return switch (slot) {
			case 0 -> gigantCd;
			case 1 -> kaminariCd;
			case 2 -> gatlingCd;
			default -> bajrangCd;
		};
	}

	public Gear5Save withAbilityCd(int slot, long end) {
		return new Gear5Save(awakened, reviveUsed, cooldownEnd, exhaustEnd,
				slot == 0 ? end : gigantCd, slot == 1 ? end : kaminariCd, slot == 2 ? end : gatlingCd, slot == 3 ? end : bajrangCd);
	}

	public Gear5Save withAwakened(boolean value, boolean revive) {
		return new Gear5Save(value, revive, cooldownEnd, exhaustEnd, gigantCd, kaminariCd, gatlingCd, bajrangCd);
	}

	public Gear5Save withCooldown(long end) {
		return new Gear5Save(awakened, reviveUsed, end, exhaustEnd, gigantCd, kaminariCd, gatlingCd, bajrangCd);
	}

	public Gear5Save withExhaust(long end) {
		return new Gear5Save(awakened, reviveUsed, cooldownEnd, end, gigantCd, kaminariCd, gatlingCd, bajrangCd);
	}

	public Gear5Save clearCooldowns() {
		return new Gear5Save(awakened, reviveUsed, 0L, 0L, 0L, 0L, 0L, 0L);
	}
}
