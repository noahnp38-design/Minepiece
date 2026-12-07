package minepiece.noah.dial;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Absorption : accroupi + clic droit maintenu, le Dial se remplit de son élément.
 *   Vent (Breath, Jet, Axe) : à l'air libre, d'autant plus vite qu'on est haut, sous la pluie, l'orage, ou en pleine chute.
 *   Feu (Flame) et chaleur (Heat) : près d'un feu, de lave, de magma, d'un four ou d'un feu de camp allumé ; le Dial
 *     avale aussi les flammes du porteur (il l'éteint). Heat profite en plus des pays chauds.
 *   Lumière (Lamp) : au soleil ou près d'une lumière vive.
 *   Nuage (Milky, Eisen) : sur les nuages des îles célestes (laine et béton blancs, neige), en altitude, sous la pluie.
 *   Coups (Impact, Reject) : garde ; les coups reçus de face (et les chutes, les explosions) sont encaissés au lieu de
 *     blesser, et emmagasinés.
 *   Son (Tone) : enregistre les sons joués à 16 blocs (DialToneMixin -> heard).
 */
public final class DialCharge {
	/** Reste fractionnaire de la charge en cours, par joueur. */
	private static final Map<UUID, Float> ACC = new ConcurrentHashMap<>();
	/** Sources repérées autour du joueur (mises à jour tous les 5 ticks) : nombre et positions. */
	private static final Map<UUID, Sources> SOURCES = new ConcurrentHashMap<>();
	/** Tone Dials en train d'enregistrer : joueur -> tick du dernier son enregistré (-1 : aucun encore). */
	private static final Map<UUID, Long> RECORDERS = new ConcurrentHashMap<>();
	/** Rayon d'écoute du Tone Dial. */
	private static final double TONE_RANGE = 16.0;

	private record Sources(int count, List<BlockPos> spots) {}

	private DialCharge() {}

	static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(DialCharge::allowDamage);
	}

	static void start(DialType type, ServerPlayer sp, ItemStack stack) {
		ACC.put(sp.getUUID(), 0.0F);
		SOURCES.remove(sp.getUUID());
		if (type == DialType.TONE) {
			RECORDERS.put(sp.getUUID(), -1L);
		}
		if (type.source == DialType.Source.HIT) {
			sp.level().playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.ARMOR_EQUIP_IRON, SoundSource.PLAYERS, 0.6F, 1.3F);
		}
	}

	static void stop(ServerPlayer sp) {
		ACC.remove(sp.getUUID());
		SOURCES.remove(sp.getUUID());
		RECORDERS.remove(sp.getUUID());
	}

	static void clear() {
		ACC.clear();
		SOURCES.clear();
		RECORDERS.clear();
	}

	/** Un tick d'absorption. */
	static void absorbTick(DialType type, ServerPlayer sp, ItemStack stack, int used) {
		ServerLevel level = sp.level();
		int charge = Dials.charge(stack);
		if (charge >= type.capacity) {
			full(sp, stack);
			return;
		}
		if (type.source == DialType.Source.HIT) {
			if (used % 20 == 0) {
				DialItem.hint(sp, Component.translatable("dial.minepiece.guard", stack.getHoverName(),
						fmt(charge / 10.0F), fmt(type.capacity / 10.0F)), ChatFormatting.GOLD);
			}
			return;
		}
		if (type.source == DialType.Source.SOUND) {
			if (used % 10 == 0) {
				DialItem.hint(sp, Component.translatable("dial.minepiece.recording", charge, type.capacity), ChatFormatting.LIGHT_PURPLE);
				level.sendParticles(ParticleTypes.NOTE, sp.getX(), sp.getY() + 2.2, sp.getZ(), 0, level.getRandom().nextInt(25) / 24.0, 0, 0, 1.0);
			}
			return;
		}
		if (used % 5 == 0 || !SOURCES.containsKey(sp.getUUID())) {
			SOURCES.put(sp.getUUID(), scan(type, sp, level));
		}
		float rate = rate(type, sp, level);
		if (type.source == DialType.Source.FIRE || type.source == DialType.Source.HEAT) {
			if (sp.isOnFire()) {
				// le Dial avale les flammes de son porteur
				sp.clearFire();
				rate += 3.0F;
				level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.5F, 1.4F);
			}
		}
		float acc = ACC.getOrDefault(sp.getUUID(), 0.0F) + rate;
		int add = (int) acc;
		ACC.put(sp.getUUID(), acc - add);
		if (add > 0) {
			Dials.setCharge(stack, type, charge + add);
		}
		if (rate > 0.0F && used % 2 == 0) {
			inflow(type, sp, level, rate);
		}
		if (used % 10 == 0) {
			int pct = Math.round(100.0F * Dials.charge(stack) / type.capacity);
			Component msg = rate <= 0.0F
					? Component.translatable("dial.minepiece.nosource." + type.source.name().toLowerCase(java.util.Locale.ROOT))
					: Component.translatable("dial.minepiece.absorbing", stack.getHoverName(), pct);
			DialItem.hint(sp, msg, rate <= 0.0F ? ChatFormatting.GRAY : ChatFormatting.AQUA);
		}
		if (used % 20 == 10 && rate > 0.0F) {
			level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), absorbSound(type), SoundSource.PLAYERS, 0.35F, 1.2F + rate * 0.1F);
		}
		if (Dials.charge(stack) >= type.capacity) {
			full(sp, stack);
		}
	}

	/** Le Dial est plein : on le dit, il brille, l'absorption s'arrête. */
	private static void full(ServerPlayer sp, ItemStack stack) {
		DialItem.hint(sp, Component.translatable("dial.minepiece.full", stack.getHoverName()), ChatFormatting.AQUA);
		sp.level().playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.5F);
		sp.stopUsingItem();
		DialItem.stop(sp);
	}

	/** Unités de charge gagnées par tick. */
	static float rate(DialType type, ServerPlayer sp, ServerLevel level) {
		Sources s = SOURCES.get(sp.getUUID());
		int n = s == null ? 0 : s.count;
		BlockPos head = BlockPos.containing(sp.getEyePosition());
		boolean sky = head.getY() >= level.getHeight(Heightmap.Types.MOTION_BLOCKING, head.getX(), head.getZ());
		float r;
		switch (type.source) {
			case WIND -> {
				if (!sky) {
					r = 0.0F;
				} else {
					double y = sp.getY();
					r = y >= 150 ? 1.0F : y >= 100 ? 0.5F : 0.25F;
					if (level.isRainingAt(head)) {
						r = Math.max(r, 0.6F) + (level.isThundering() ? 1.0F : 0.0F);
					}
				}
				// vent relatif : en pleine chute ou lancé à toute vitesse, le Dial se remplit vite
				double speed = sp.getDeltaMovement().length();
				if (speed > 0.6) {
					r += (float) Math.min(1.5, speed);
				}
				r *= type == DialType.JET ? 0.6F : type == DialType.AXE ? 0.5F : 1.0F;
			}
			case FIRE -> r = Math.min(3.0F, n * 0.4F);
			case HEAT -> {
				r = Math.min(3.0F, n * 0.4F);
				float temp = level.getBiome(sp.blockPosition()).value().getBaseTemperature();
				if (temp >= 1.5F) {
					r += 0.6F;
				} else if (temp >= 0.95F) {
					r += 0.3F;
				}
			}
			case LIGHT -> {
				int light = level.getMaxLocalRawBrightness(head);
				r = light >= 14 ? 2.0F : light >= 11 ? 1.0F : light >= 7 ? 0.3F : 0.0F;
			}
			case CLOUD -> {
				r = Math.min(2.5F, n * 0.1F);
				if (sky && sp.getY() >= 150) {
					r += 0.5F;
				}
				if (sky && level.isRainingAt(head)) {
					r += 0.3F;
				}
				r *= type == DialType.EISEN ? 0.4F : 1.0F;
			}
			default -> r = 0.0F;
		}
		return r;
	}

	/** Repère les sources autour du joueur (feu / chaleur : rayon 4 ; nuages : sous et autour des pieds). */
	private static Sources scan(DialType type, ServerPlayer sp, ServerLevel level) {
		List<BlockPos> spots = new ArrayList<>();
		int count = 0;
		BlockPos c = sp.blockPosition();
		switch (type.source) {
			case FIRE, HEAT -> {
				for (BlockPos p : BlockPos.betweenClosed(c.offset(-4, -2, -4), c.offset(4, 3, 4))) {
					if (hot(level.getBlockState(p))) {
						count++;
						if (spots.size() < 12) {
							spots.add(p.immutable());
						}
					}
				}
			}
			case CLOUD -> {
				for (BlockPos p : BlockPos.betweenClosed(c.offset(-2, -3, -2), c.offset(2, 1, 2))) {
					if (cloud(level.getBlockState(p))) {
						count++;
						if (spots.size() < 12) {
							spots.add(p.immutable());
						}
					}
				}
			}
			default -> {
			}
		}
		return new Sources(count, spots);
	}

	static boolean hot(BlockState s) {
		if (s.is(BlockTags.FIRE) || s.is(Blocks.LAVA) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.LAVA_CAULDRON)) {
			return true;
		}
		if (s.getBlock() instanceof CampfireBlock) {
			return s.getValue(CampfireBlock.LIT);
		}
		if (s.getBlock() instanceof AbstractFurnaceBlock) {
			return s.getValue(AbstractFurnaceBlock.LIT);
		}
		return false;
	}

	/** Les nuages des îles célestes (laine et béton blancs, neige, calcite, béton bleu ciel) et ceux des Dials. */
	static boolean cloud(BlockState s) {
		return s.is(Blocks.WOOL.pick(DyeColor.WHITE)) || s.is(Blocks.CONCRETE.pick(DyeColor.WHITE)) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.POWDER_SNOW)
				|| s.is(Blocks.CONCRETE.pick(DyeColor.LIGHT_BLUE)) || s.is(Blocks.CALCITE) || s.is(Dials.MILKY_CLOUD) || s.is(Dials.EISEN_CLOUD);
	}

	/** Particules qui convergent vers le Dial (l'élément est aspiré). */
	private static void inflow(DialType type, ServerPlayer sp, ServerLevel level, float rate) {
		Vec3 hand = hand(sp);
		ParticleOptions p = switch (type.source) {
			case FIRE -> ParticleTypes.FLAME;
			case HEAT -> ParticleTypes.WHITE_SMOKE;
			case LIGHT -> ParticleTypes.END_ROD;
			case CLOUD -> ParticleTypes.CLOUD;
			default -> ParticleTypes.CLOUD;
		};
		Sources s = SOURCES.get(sp.getUUID());
		int n = Math.min(4, 1 + (int) rate);
		for (int i = 0; i < n; i++) {
			Vec3 from;
			if (s != null && !s.spots.isEmpty() && (type.source == DialType.Source.FIRE || type.source == DialType.Source.HEAT
					|| type.source == DialType.Source.CLOUD)) {
				BlockPos b = s.spots.get(level.getRandom().nextInt(s.spots.size()));
				from = Vec3.atCenterOf(b).add(0, 0.4, 0);
			} else {
				double a = level.getRandom().nextDouble() * Math.PI * 2.0;
				double r = 1.8 + level.getRandom().nextDouble();
				from = hand.add(Math.cos(a) * r, (level.getRandom().nextDouble() - 0.3) * 1.6, Math.sin(a) * r);
			}
			Vec3 d = hand.subtract(from);
			double len = d.length();
			if (len < 0.05) {
				continue;
			}
			// vitesse = distance / ~10 ticks : la particule arrive sur le Dial
			level.sendParticles(p, from.x, from.y, from.z, 0, d.x / len, d.y / len, d.z / len, Math.min(0.6, len / 10.0));
		}
	}

	private static SoundEvent absorbSound(DialType type) {
		return switch (type.source) {
			case WIND -> SoundEvents.BREEZE_INHALE;
			case FIRE, HEAT -> SoundEvents.FIRE_AMBIENT;
			case LIGHT -> SoundEvents.AMETHYST_BLOCK_RESONATE;
			case CLOUD -> SoundEvents.WOOL_PLACE;
			default -> SoundEvents.AMETHYST_BLOCK_RESONATE;
		};
	}

	/** Position approximative du Dial tenu en main. */
	static Vec3 hand(ServerPlayer sp) {
		return sp.getEyePosition().add(sp.getLookAngle().scale(0.55)).add(0, -0.35, 0);
	}

	// ---- Impact et Reject : la garde encaisse les coups

	private static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (!(entity instanceof ServerPlayer sp) || !sp.isUsingItem() || !DialItem.ABSORBING.contains(sp.getUUID())) {
			return true;
		}
		ItemStack use = sp.getUseItem();
		if (!(use.getItem() instanceof DialItem dial) || dial.type.source != DialType.Source.HIT) {
			return true;
		}
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypeTags.IS_FIRE)
				|| source.is(DamageTypeTags.IS_DROWNING) || source.is(DamageTypeTags.IS_FREEZING)) {
			return true;
		}
		boolean fall = source.is(DamageTypeTags.IS_FALL);
		boolean physical = fall || source.is(DamageTypeTags.IS_EXPLOSION) || source.getDirectEntity() != null || source.getEntity() != null;
		if (!physical) {
			return true;
		}
		// la garde ne couvre que l'avant
		Vec3 from = source.getSourcePosition();
		if (from != null && !fall) {
			Vec3 to = from.subtract(sp.position()).multiply(1, 0, 1);
			Vec3 look = sp.getLookAngle().multiply(1, 0, 1);
			if (to.lengthSqr() > 0.01 && look.lengthSqr() > 0.01 && to.normalize().dot(look.normalize()) < 0.1) {
				return true;
			}
		}
		DialType type = dial.type;
		int charge = Dials.charge(use);
		if (charge >= type.capacity) {
			return true;
		}
		Dials.setCharge(use, type, charge + Math.max(1, Math.round(amount * 10.0F)));
		ServerLevel level = sp.level();
		Vec3 h = hand(sp);
		level.sendParticles(ParticleTypes.CRIT, h.x, h.y, h.z, 10, 0.2, 0.2, 0.2, 0.25);
		level.sendParticles(type == DialType.REJECT ? ParticleTypes.ENCHANTED_HIT : ParticleTypes.WAX_ON, h.x, h.y, h.z, 6, 0.25, 0.25, 0.25, 0.4);
		level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 0.8F, 0.6F);
		level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.HEAVY_CORE_PLACE, SoundSource.PLAYERS, 0.7F, 1.2F);
		if (fall) {
			sp.resetFallDistance();
		}
		int now = Dials.charge(use);
		DialItem.hint(sp, Component.translatable("dial.minepiece.absorbed", use.getHoverName(), fmt(now / 10.0F), fmt(type.capacity / 10.0F)),
				ChatFormatting.GOLD);
		if (now >= type.capacity) {
			full(sp, use);
		}
		return false;
	}

	static String fmt(float v) {
		return String.format(java.util.Locale.ROOT, "%.1f", v);
	}

	// ---- Tone Dial : enregistrement

	/** Un son vient d'être joué dans le monde (appelé par DialToneMixin). */
	public static void heard(ServerLevel level, double x, double y, double z, Holder<SoundEvent> sound, float volume, float pitch) {
		if (RECORDERS.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, Long> e : RECORDERS.entrySet()) {
			ServerPlayer sp = level.getServer().getPlayerList().getPlayer(e.getKey());
			if (sp == null || sp.level() != level || sp.distanceToSqr(x, y, z) > TONE_RANGE * TONE_RANGE || !sp.isUsingItem()) {
				continue;
			}
			ItemStack use = sp.getUseItem();
			if (!(use.getItem() instanceof DialItem dial) || dial.type != DialType.TONE) {
				continue;
			}
			List<Dials.ToneNote> notes = new ArrayList<>(Dials.tone(use));
			if (notes.size() >= DialType.TONE.capacity) {
				continue;
			}
			long now = level.getGameTime();
			long last = e.getValue();
			int delay = last < 0 ? 0 : (int) Mth.clamp(now - last, 0, 100);
			notes.add(new Dials.ToneNote(sound.value().location(), volume, pitch, delay));
			Dials.setTone(use, notes);
			e.setValue(now);
		}
	}
}
