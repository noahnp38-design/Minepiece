package minepiece.noah.dial;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Recharge passive des Dials (une fois par seconde), dans l'inventaire OU dans un emplacement de Dial :
 *  - Flash, Lamp : à la lumière du jour, ciel visible (le Lamp allumé se vide au lieu de se remplir) ;
 *  - Breath : à l'air libre, quand on ne s'en sert pas ;
 *  - Jet : une charge toutes les 12 s ;
 *  - Milky : un nuage toutes les 30 s dans le ciel (Y ≥ 95 ou île céleste) ;
 *  - Heat : près d'une source de chaleur (feu, feu de camp allumé, lave, magma, fourneau allumé) ou dans le Nether.
 * Les Dials qui absorbent (Impact, Reject, Axe, Flame) ne se rechargent JAMAIS seuls : pas de boucle infinie.
 * Skypiéens : +10 % sur les Dials non offensifs (DialRules.SKYPIEAN_BONUS).
 */
public final class DialRecharge {
	private DialRecharge() {}

	/** Un tick d'un Dial porté par p (held : dans une main ; slot : emplacement de Dial, sinon null). */
	public static void tick(ServerPlayer p, ItemStack stack, boolean held, DialSource slot) {
		DialType t = Dials.type(stack);
		if (t == null || t.offensive() && t != DialType.FLASH) {
			return;
		}
		ServerLevel level = (ServerLevel) p.level();
		long now = level.getGameTime();
		if ((now + p.getId()) % 20 != 0) {
			return;
		}
		if (DialRuntime.busyWith(p, slot != null ? slot : held ? DialSource.MAIN_HAND : null) && t != DialType.LAMP) {
			return;
		}
		DialData d = Dials.data(stack);
		float f = Dials.rechargeFactor(p, t);
		DialData n = d;
		BlockPos head = BlockPos.containing(p.getEyePosition());
		switch (t) {
			case FLASH -> {
				if (sunny(level, head)) {
					n = d.withEnergy(Math.min(t.capacity, d.energy() + 1.0F));
				}
			}
			case LAMP -> {
				boolean lit = d.mode() > 0 && d.energy() > 0.0F && (held || slot != null);
				if (lit) {
					n = d.withEnergy(Math.max(0.0F, d.energy() - (d.mode() == 2 ? 2.0F : 1.0F)));
				} else if (sunny(level, head)) {
					n = d.withEnergy(Math.min(t.capacity, d.energy() + 3.0F * f));
				}
			}
			case BREATH -> {
				if (Dials.cooldownLeft(stack, now) == 0 && level.canSeeSky(head)) {
					n = d.withEnergy(Math.min(t.capacity, d.energy() + 1.0F * f));
				}
			}
			case JET -> n = byTimer(d, t, now, (long) (DialRules.JET_CHARGE_TIME / f), true);
			case MILKY -> n = byTimer(d, t, now, (long) (DialRules.MILKY_REGEN / f), DialCombat.skyZone(level, p.blockPosition()));
			case HEAT -> {
				float heat = heatAround(level, p.blockPosition());
				if (heat > 0.0F) {
					n = d.withEnergy(Math.min(t.capacity, d.energy() + heat * f));
				}
			}
			default -> {
			}
		}
		if (n != d) {
			Dials.set(stack, n);
			if (slot != null) {
				DialGear.resync(p);
			}
		}
	}

	/** Recharge par minuterie (une unité par période) ; active : les conditions sont réunies (sinon la minuterie attend). */
	private static DialData byTimer(DialData d, DialType t, long now, long period, boolean active) {
		if (d.energy() >= t.capacity - 1.0E-3F) {
			return d.timer() != 0L ? d.withTimer(0L) : d;
		}
		if (!active) {
			return d;
		}
		if (d.timer() == 0L) {
			return d.withTimer(now + period);
		}
		if (now >= d.timer()) {
			float e = Math.min(t.capacity, (float) Math.floor(d.energy() + 1.0E-3F) + 1.0F);
			return d.withEnergy(e).withTimer(e >= t.capacity ? 0L : now + period);
		}
		return d;
	}

	/** Jour, ciel visible, pas de pluie. */
	static boolean sunny(Level level, BlockPos pos) {
		return level.isBrightOutside() && !level.isRaining() && level.canSeeSky(pos);
	}

	/** Chaleur reçue par seconde près d'ici (0 si rien). */
	static float heatAround(ServerLevel level, BlockPos at) {
		if (level.dimension() == Level.NETHER) {
			return 1.0F;
		}
		float best = 0.0F;
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -3; dx <= 3; dx++) {
			for (int dy = -2; dy <= 2; dy++) {
				for (int dz = -3; dz <= 3; dz++) {
					BlockState s = level.getBlockState(m.setWithOffset(at, dx, dy, dz));
					float h = 0.0F;
					if (s.is(BlockTags.FIRE) || s.is(Blocks.LAVA) || s.is(Blocks.LAVA_CAULDRON)) {
						h = 2.0F;
					} else if (s.getBlock() instanceof CampfireBlock && s.getValue(CampfireBlock.LIT)) {
						h = 1.5F;
					} else if (s.is(Blocks.MAGMA_BLOCK)) {
						h = 1.0F;
					} else if (s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT)
							&& (s.is(Blocks.FURNACE) || s.is(Blocks.BLAST_FURNACE) || s.is(Blocks.SMOKER))) {
						h = 1.5F;
					}
					best = Math.max(best, h);
				}
			}
		}
		return best;
	}
}
