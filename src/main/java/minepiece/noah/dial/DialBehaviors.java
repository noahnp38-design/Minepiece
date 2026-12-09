package minepiece.noah.dial;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import minepiece.noah.dial.DialRuntime.Active;
import minepiece.noah.dial.DialRuntime.Ctx;
import minepiece.noah.dial.DialRuntime.Start;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Ce que fait chaque Dial (côté serveur). Commandes communes :
 *  - Impact, Reject, Axe, Flame : clic droit MAINTENU = posture d'absorption (2 s au plus) ; Maj + clic droit = relâcher ;
 *  - Flash : clic droit = éclair ; Breath : clic droit = rafale, Maj = propulsion ; Jet : clic droit = ruée ;
 *  - Milky : clic droit = chemin de nuages (dans le ciel) ; Heat : clic droit = cuire (aliment dans l'autre main),
 *    Maj = chaleur ; Lamp : clic droit = allumer / éteindre, Maj = intensité ; Tone : Maj = enregistrer,
 *    clic droit = écouter ; Vision : clic droit = prendre une image, Maj = album.
 * Valeurs : DialRules. Absorption des coups : DialAbsorb. Recharge seule : DialRecharge.
 */
public final class DialBehaviors {
	private DialBehaviors() {}

	public abstract static class Behavior {
		/** Appui : ce qui démarre (null : refusé, le joueur a été prévenu). */
		public abstract Start press(Ctx c, boolean shift);

		/** Un tick de l'action (t = 0 au moment de l'appui). */
		public void tick(Ctx c, Active a, int t) {}

		/** Fin de l'action (relâchée, terminée ou annulée). present : le Dial est toujours à sa place. */
		public void end(Ctx c, Active a, int t, boolean cancelled, boolean present) {}
	}

	private static final Map<DialType, Behavior> ALL = new EnumMap<>(DialType.class);

	static {
		ALL.put(DialType.IMPACT, new Impact());
		ALL.put(DialType.REJECT, new Reject());
		ALL.put(DialType.AXE, new Axe());
		ALL.put(DialType.FLAME, new Flame());
		ALL.put(DialType.FLASH, new Flash());
		ALL.put(DialType.BREATH, new Breath());
		ALL.put(DialType.JET, new Jet());
		ALL.put(DialType.MILKY, new Milky());
		ALL.put(DialType.HEAT, new Heat());
		ALL.put(DialType.LAMP, new Lamp());
		ALL.put(DialType.TONE, new Tone());
		ALL.put(DialType.VISION, new Vision());
	}

	public static Behavior of(DialType t) {
		return ALL.get(t);
	}

	// ------------------------------------------------------------------ outils

	/** Posture d'absorption commune (Impact, Reject, Axe, Flame). */
	static Start absorb(Ctx c, DialAnim anim) {
		c.sound(DialSounds.SHELL_OPEN, c.emission(), 0.6F, 0.9F + c.level().getRandom().nextFloat() * 0.15F);
		if (Dials.isFull(c.stack())) {
			c.message("message.minepiece.dial.full");
		}
		return new Start(anim, DialRules.ABSORB_MAX, true, 0, Dials.fill(c.stack()), DialData.ACT_ABSORB);
	}

	/** Le Dial n'a pas assez d'énergie : déclic creux. */
	static Start empty(Ctx c) {
		c.sound(DialSounds.EMPTY, c.emission(), 0.7F, 1.0F);
		c.fx(DialNet.FX_EMPTY, c.emission(), c.p().getLookAngle(), 0.0F);
		c.message("message.minepiece.dial.empty", c.stack().getHoverName());
		return null;
	}

	static float pitch(Ctx c, float base) {
		return base + (c.level().getRandom().nextFloat() - 0.5F) * 0.1F;
	}

	// ------------------------------------------------------------------ Impact Dial

	/** Encaisse les chocs en posture ; Maj : les rend d'un coup devant soi (onde de pression, sans boule d'énergie). */
	static final class Impact extends Behavior {
		@Override
		public Start press(Ctx c, boolean shift) {
			if (!shift) {
				return absorb(c, DialAnim.IMPACT_BLOCK);
			}
			float e = c.data().energy();
			if (e < 0.05F) {
				return empty(c);
			}
			c.sound(DialSounds.IMPACT_PREP, c.emission(), 0.7F, pitch(c, 1.0F));
			return new Start(DialAnim.IMPACT_RELEASE, DialRules.IMPACT_RELEASE, false, 1, e / c.type().capacity, DialData.ACT_RELEASE);
		}

		@Override
		public void tick(Ctx c, Active a, int t) {
			if (a.start.variant() != 1 || t != DialRules.IMPACT_HIT) {
				return;
			}
			float e = c.data().energy();
			float dmg = Math.min(e, DialRules.IMPACT_MAX_DAMAGE);
			float power = e / c.type().capacity;
			Vec3 from = c.emission();
			Vec3 dir = c.p().getLookAngle();
			for (LivingEntity target : DialCombat.cone(c.level(), c.p(), from, dir, DialRules.IMPACT_RANGE, 50.0)) {
				boolean dodged = DialCombat.logiaDodges(target, c.p());
				DialCombat.hurt(c.level(), target, DialCombat.source(c.level(), DialCombat.IMPACT, c.p(), c.p()), dmg, c.p(), true, false);
				if (!dodged) {
					DialCombat.push(target, dir.scale(0.35 + 0.85 * power).add(0, 0.2 + 0.15 * power, 0));
				}
			}
			c.set(c.data().withEnergy(0.0F));
			a.committed = true;
			c.sound(DialSounds.IMPACT_RELEASE, from, 1.2F + power * 0.6F, pitch(c, 1.0F - power * 0.15F));
			c.fx(DialNet.FX_IMPACT, from, dir, power);
			c.cooldown(c.type().cooldown);
			c.wear(1);
		}
	}

	// ------------------------------------------------------------------ Reject Dial

	/**
	 * Comme l'Impact, mais rend 2,5 fois l'énergie (30 au plus) en 1,2 s ; le corps du lanceur encaisse le contrecoup
	 * (jusqu'à 8 points de vie selon la charge) : ni l'armure ni un Logia ne l'annulent, et changer d'objet après le coup
	 * ne l'évite pas.
	 */
	static final class Reject extends Behavior {
		@Override
		public Start press(Ctx c, boolean shift) {
			if (!shift) {
				return absorb(c, DialAnim.ABSORB);
			}
			float e = c.data().energy();
			if (e < 0.05F) {
				return empty(c);
			}
			float power = e / c.type().capacity;
			c.sound(DialSounds.REJECT_CHARGE, c.emission(), 1.0F, pitch(c, 1.0F));
			c.fx(DialNet.FX_REJECT_CHARGE, c.emission(), c.p().getLookAngle(), power);
			return new Start(DialAnim.REJECT_RELEASE, DialRules.REJECT_RELEASE, false, 1, power, DialData.ACT_RELEASE);
		}

		@Override
		public void tick(Ctx c, Active a, int t) {
			if (a.start.variant() != 1) {
				return;
			}
			if (t == DialRules.REJECT_HIT) {
				float e = c.data().energy();
				float power = e / c.type().capacity;
				float dmg = Math.min(e * DialRules.REJECT_MULT, DialRules.REJECT_MAX_DAMAGE);
				Vec3 from = c.emission();
				Vec3 dir = c.p().getLookAngle();
				for (LivingEntity target : DialCombat.cone(c.level(), c.p(), from, dir, DialRules.REJECT_RANGE, 55.0)) {
					boolean dodged = DialCombat.logiaDodges(target, c.p());
					DialCombat.hurt(c.level(), target, DialCombat.source(c.level(), DialCombat.REJECT, c.p(), c.p()), dmg, c.p(), true, false);
					if (!dodged) {
						DialCombat.push(target, dir.scale(0.9 + 1.4 * power).add(0, 0.3 + 0.25 * power, 0));
					}
				}
				a.b = DialRules.REJECT_MAX_RECOIL * Math.min(1.0F, power);
				a.committed = true;
				c.set(c.data().withEnergy(0.0F));
				c.sound(DialSounds.REJECT_RELEASE, from, 2.0F, pitch(c, 0.95F));
				c.fx(DialNet.FX_REJECT_BLAST, from, dir, power);
				c.cooldown(c.type().cooldown);
				c.wear(DialRules.REJECT_WEAR);
			} else if (t == DialRules.REJECT_RECOIL) {
				recoil(c, a);
			}
		}

		@Override
		public void end(Ctx c, Active a, int t, boolean cancelled, boolean present) {
			recoil(c, a);   // le contrecoup dû tombe même si l'action est interrompue après le coup
		}

		private static void recoil(Ctx c, Active a) {
			float r = a.b;
			a.b = 0.0F;
			ServerPlayer p = c.p();
			if (!a.committed || r <= 0.0F || !p.isAlive()) {
				return;
			}
			p.setInvulnerableTime(0);
			p.damageCooldownTime = 0;
			p.hurtServer(c.level(), DialCombat.source(c.level(), DialCombat.RECOIL, null, null), r);
			Vec3 back = p.getLookAngle().multiply(1, 0, 1);
			if (back.lengthSqr() > 1.0E-4) {
				DialCombat.push(p, back.normalize().scale(-0.55).add(0, 0.18, 0));
			}
			p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 1));
			c.sound(DialSounds.REJECT_RECOIL, p.position().add(0, 1.0, 0), 1.1F, pitch(c, 0.9F));
			c.fx(DialNet.FX_REJECT_RECOIL, p.position().add(0, 1.0, 0), back.scale(-1), r / DialRules.REJECT_MAX_RECOIL);
		}
	}

	// ------------------------------------------------------------------ Axe Dial

	/** Encaisse les coups tranchants (ou s'aiguise sur une meule) ; Maj : lance une lame d'air de 14 blocs. */
	static final class Axe extends Behavior {
		@Override
		public Start press(Ctx c, boolean shift) {
			if (!shift) {
				return absorb(c, DialAnim.ABSORB);
			}
			if (c.data().energy() < DialRules.AXE_COST) {
				return empty(c);
			}
			return new Start(DialAnim.AXE_SLASH, DialRules.AXE_RELEASE, false, 1, Dials.fill(c.stack()), DialData.ACT_RELEASE);
		}

		@Override
		public void tick(Ctx c, Active a, int t) {
			if (a.start.variant() != 1 || t != DialRules.AXE_FIRE) {
				return;
			}
			Vec3 from = c.emission();
			Vec3 dir = c.p().getLookAngle();
			AirBladeEntity blade = new AirBladeEntity(c.level(), c.p(), from, dir);
			c.level().addFreshEntity(blade);
			c.set(c.data().withEnergy(Math.max(0.0F, c.data().energy() - DialRules.AXE_COST)));
			a.committed = true;
			c.sound(DialSounds.AXE_SLASH, from, 1.1F, pitch(c, 1.0F));
			c.fx(DialNet.FX_AXE, from, dir, 1.0F);
			c.cooldown(c.type().cooldown);
			c.wear(1);
		}
	}

	// ------------------------------------------------------------------ Flame Dial

	/**
	 * Boit les flammes reçues en posture (ou un feu, un feu de camp : clic droit dessus) ; Maj maintenu : jet de flammes
	 * en cône (6 blocs, 2 s au plus, 10 dégâts directs cumulés au plus par cible). Les cibles brûlent un peu ; le terrain
	 * jamais (aucun bloc de feu posé).
	 */
	static final class Flame extends Behavior {
		@Override
		public Start press(Ctx c, boolean shift) {
			if (!shift) {
				return absorb(c, DialAnim.ABSORB);
			}
			if (c.data().energy() < 0.5F) {
				return empty(c);
			}
			return new Start(DialAnim.FLAME_CHANNEL, DialRules.FLAME_CHANNEL, true, 1, Dials.fill(c.stack()), DialData.ACT_CHANNEL);
		}

		@Override
		public void tick(Ctx c, Active a, int t) {
			if (a.start.variant() != 1) {
				return;
			}
			Vec3 from = c.emission();
			Vec3 dir = c.p().getLookAngle();
			if (t == 0) {
				a.a = c.data().energy();
				c.sound(DialSounds.FLAME_START, from, 1.0F, pitch(c, 1.0F));
				c.fx(DialNet.FX_FLAME_START, from, dir, 1.0F);
			}
			if (t % 20 == 0) {
				c.sound(DialSounds.FLAME_LOOP, from, 0.9F, pitch(c, 1.0F));
			}
			a.a -= DialRules.FLAME_PER_TICK;
			a.committed = true;
			if (t % 2 == 0) {
				for (LivingEntity target : DialCombat.cone(c.level(), c.p(), from, dir, DialRules.FLAME_RANGE, 22.0)) {
					if (target.fireImmune()) {
						continue;
					}
					float[] rec = a.dealt.computeIfAbsent(target.getId(), k -> new float[] {0.0F, -100.0F});
					if (t - rec[1] < 5 || rec[0] >= DialRules.FLAME_MAX_DAMAGE) {
						continue;
					}
					float dmg = Math.min(DialRules.FLAME_HIT, DialRules.FLAME_MAX_DAMAGE - rec[0]);
					if (DialCombat.hurt(c.level(), target, DialCombat.source(c.level(), DialCombat.FLAME, c.p(), c.p()), dmg, c.p(), false, true)) {
						rec[0] += dmg;
					}
					rec[1] = t;
					target.igniteForSeconds(2.0F);
				}
			}
			if (t % 10 == 9) {
				c.set(c.data().withEnergy(Math.max(0.0F, a.a)));
			}
			if (a.a <= 0.0F) {
				DialRuntime.finish(c.p(), a, false);
			}
		}

		@Override
		public void end(Ctx c, Active a, int t, boolean cancelled, boolean present) {
			if (a.start.variant() != 1 || !a.committed || !present) {
				return;
			}
			c.set(c.data().withEnergy(Math.max(0.0F, a.a)));
			c.sound(DialSounds.FLAME_END, c.emission(), 0.8F, pitch(c, 1.0F));
			c.cooldown(c.type().cooldown);
			c.wear(1);
		}
	}

	// ------------------------------------------------------------------ Flash Dial

	/**
	 * Éclair aveuglant (rayon 6) : aveugle 1,5 s les créatures TOURNÉES vers le Dial et qui le voient (pas celles de dos,
	 * ni derrière un mur). Aucun dégât. Les monstres éblouis perdent leur cible un instant.
	 */
	static final class Flash extends Behavior {
		@Override
		public Start press(Ctx c, boolean shift) {
			if (c.data().energy() < DialRules.FLASH_COST) {
				return empty(c);
			}
			c.sound(DialSounds.FLASH_CHARGE, c.emission(), 0.6F, pitch(c, 1.0F));
			return new Start(DialAnim.FLASH_ACTIVATE, DialRules.FLASH_RELEASE, false, 0, 1.0F, DialData.ACT_RELEASE);
		}

		@Override
		public void tick(Ctx c, Active a, int t) {
			if (t != DialRules.FLASH_AT) {
				return;
			}
			Vec3 from = c.emission();
			double r = DialRules.FLASH_RADIUS;
			for (LivingEntity e : c.level().getEntitiesOfClass(LivingEntity.class, new AABB(from, from).inflate(r),
					e -> e != c.p() && e.isAlive() && !e.isSpectator())) {
				Vec3 eye = e.getEyePosition();
				Vec3 toSrc = from.subtract(eye);
				double dist = toSrc.length();
				if (dist > r || dist < 1.0E-3 || !DialCombat.visible(c.level(), from, e)) {
					continue;
				}
				double facing = e.getViewVector(1.0F).dot(toSrc.scale(1.0 / dist));
				if (facing < 0.3) {
					continue;   // de dos : pas ébloui
				}
				float strength = (float) Mth.clamp((facing - 0.3) / 0.7, 0.2, 1.0) * (float) (1.0 - dist / r * 0.5);
				e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, DialRules.FLASH_BLIND, 0), c.p());
				if (e instanceof ServerPlayer sp) {
					ServerPlayNetworking.send(sp, new DialNet.DazzlePayload(strength, from.x, from.y, from.z));
				}
				if (e instanceof Mob mob) {
					if (mob.getTarget() == c.p()) {
						mob.setTarget(null);
					}
					mob.getNavigation().stop();
					mob.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, DialRules.FLASH_BLIND, 2), c.p());
				}
			}
			c.set(c.data().withEnergy(Math.max(0.0F, c.data().energy() - DialRules.FLASH_COST)));
			c.sound(DialSounds.FLASH, from, 1.2F, pitch(c, 1.0F));
			c.fx(DialNet.FX_FLASH, from, c.p().getLookAngle(), 1.0F);
			c.cooldown(c.type().cooldown);
			c.wear(1);
		}
	}

	// ------------------------------------------------------------------ Breath Dial

	/** Rafale qui repousse ce qui est devant ; Maj : propulsion (le souffle part vers l'arrière, on file vers l'avant). */
	static final class Breath extends Behavior {
		@Override
		public Start press(Ctx c, boolean shift) {
			if (c.data().energy() < DialRules.BREATH_COST) {
				return empty(c);
			}
			return shift ? new Start(DialAnim.RELEASE, 8, false, 1, 1.0F, DialData.ACT_RELEASE)
					: new Start(DialAnim.BREATH_PUSH, DialRules.BREATH_RELEASE, false, 0, 1.0F, DialData.ACT_RELEASE);
		}

		@Override
		public void tick(Ctx c, Active a, int t) {
			Vec3 look = c.p().getLookAngle();
			if (a.start.variant() == 0 && t == DialRules.BREATH_AT) {
				Vec3 from = c.emission();
				for (LivingEntity e : DialCombat.cone(c.level(), c.p(), from, look, DialRules.BREATH_RANGE, 45.0)) {
					double d = e.getBoundingBox().getCenter().distanceTo(from);
					double k = Mth.clamp(1.0 - d / (DialRules.BREATH_RANGE + 1.0), 0.25, 1.0);
					DialCombat.push(e, look.scale(1.3 * k).add(0, 0.22 * k, 0));
				}
				done(c, a, from, look, DialSounds.BREATH_GUST, DialNet.FX_BREATH_GUST);
			} else if (a.start.variant() == 1 && t == 2) {
				ServerPlayer p = c.p();
				p.resetFallDistance();
				DialCombat.setVelocity(p, look.scale(DialRules.BREATH_PROPEL).add(0, 0.25, 0));
				Vec3 behind = p.position().add(0, 0.9, 0).subtract(look.scale(0.6));
				done(c, a, behind, look.scale(-1), DialSounds.BREATH_PROPEL, DialNet.FX_BREATH_PROPEL);
			}
		}

		private static void done(Ctx c, Active a, Vec3 at, Vec3 dir, SoundEvent s, int fx) {
			c.set(c.data().withEnergy(Math.max(0.0F, c.data().energy() - DialRules.BREATH_COST)));
			a.committed = true;
			c.sound(s, at, 1.0F, pitch(c, 1.0F));
			c.fx(fx, at, dir, 1.0F);
			c.cooldown(c.type().cooldown);
			c.wear(1);
		}
	}

	// ------------------------------------------------------------------ Jet Dial

	/**
	 * Ruée de 10 à 12 blocs, déplacement régulier piloté par le serveur (jamais de téléportation ; les murs arrêtent le
	 * joueur). 2 charges, 12 s par charge ; utilisable en l'air, mais pas de vol : la ruée reste presque horizontale.
	 */
	static final class Jet extends Behavior {
		@Override
		public Start press(Ctx c, boolean shift) {
			DialData d = c.data();
			if (d.energy() < 1.0F - 1.0E-3F) {
				long left = Math.max(0L, d.timer() - c.now());
				c.sound(DialSounds.EMPTY, c.emission(), 0.7F, 1.0F);
				c.message("message.minepiece.dial.jet_empty", String.format(Locale.ROOT, "%.1f", left / 20.0F));
				return null;
			}
			return new Start(DialAnim.JET_DASH, DialRules.JET_DASH, false, 0, 1.0F, DialData.ACT_RELEASE);
		}

		@Override
		public void tick(Ctx c, Active a, int t) {
			ServerPlayer p = c.p();
			if (t == 0) {
				Vec3 look = p.getLookAngle();
				Vec3 dir = new Vec3(look.x, Mth.clamp(look.y, -0.35, 0.3), look.z);
				if (dir.lengthSqr() < 1.0E-4) {
					dir = new Vec3(0, 0, 1);
				}
				a.dir = dir.normalize();
				DialData d = c.data();
				long timer = d.timer() > c.now() ? d.timer() : c.now() + (long) (DialRules.JET_CHARGE_TIME / Dials.rechargeFactor(p, c.type()));
				c.set(d.withEnergy(Math.max(0.0F, d.energy() - 1.0F)).withTimer(timer));
				a.committed = true;
				c.sound(DialSounds.JET_DASH, p.position().add(0, 1, 0), 1.2F, pitch(c, 1.0F));
				c.fx(DialNet.FX_JET_START, p.position().add(0, 0.9, 0), a.dir, 1.0F);
				c.cooldown(c.type().cooldown);
				c.wear(1);
			}
			float ease = t == 0 ? 0.8F : t >= DialRules.JET_DASH - 1 ? 0.75F : 1.0F;
			p.resetFallDistance();
			DialCombat.setVelocity(p, a.dir.scale(DialRules.JET_SPEED * ease));
		}

		@Override
		public void end(Ctx c, Active a, int t, boolean cancelled, boolean present) {
			if (!a.committed || !c.p().isAlive()) {
				return;
			}
			c.p().resetFallDistance();
			DialCombat.setVelocity(c.p(), a.dir.scale(0.32));
			c.fx(DialNet.FX_JET_END, c.p().position().add(0, 0.9, 0), a.dir, 1.0F);
		}
	}

	// ------------------------------------------------------------------ Milky Dial

	/**
	 * Flot de nuage : un chemin praticable de 12 blocs qui dure 10 s, seulement dans le ciel (îles célestes, Y ≥ 95).
	 * Le nuage ne remplace JAMAIS un bloc (il ne se pose que dans l'air) et disparaît toujours (bloc temporaire).
	 */
	static final class Milky extends Behavior {
		@Override
		public Start press(Ctx c, boolean shift) {
			if (!DialCombat.skyZone(c.level(), c.p().blockPosition())) {
				c.sound(DialSounds.EMPTY, c.emission(), 0.7F, 1.0F);
				c.message("message.minepiece.dial.milky_sky", DialRules.MILKY_SKY_Y);
				return null;
			}
			if (c.data().energy() < 1.0F - 1.0E-3F) {
				return empty(c);
			}
			return new Start(DialAnim.MILKY_RELEASE, DialRules.MILKY_RELEASE, false, 0, 1.0F, DialData.ACT_RELEASE);
		}

		@Override
		public void tick(Ctx c, Active a, int t) {
			ServerPlayer p = c.p();
			if (t == 0) {
				Vec3 look = p.getLookAngle();
				Vec3 h = new Vec3(look.x, 0, look.z);
				if (h.lengthSqr() < 1.0E-4) {
					float yaw = p.getYRot() * Mth.DEG_TO_RAD;
					h = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
				}
				h = h.normalize();
				double slope = Mth.clamp(look.y / Math.max(0.2, Math.sqrt(look.x * look.x + look.z * look.z)), -0.6, 0.6);
				Vec3 side = new Vec3(-h.z, 0, h.x);
				List<List<BlockPos>> path = new ArrayList<>();
				Vec3 base = p.position().add(0, -0.5, 0);
				for (int i = 0; i < DialRules.MILKY_LENGTH; i++) {
					Vec3 center = base.add(h.scale(1.2 + i)).add(0, slope * (i + 0.5), 0);
					List<BlockPos> seg = new ArrayList<>(3);
					for (int s = -1; s <= 1; s++) {
						BlockPos bp = BlockPos.containing(center.add(side.scale(s)));
						if (!seg.contains(bp)) {
							seg.add(bp);
						}
					}
					path.add(seg);
				}
				a.extra = path;
				c.set(c.data().withEnergy(Math.max(0.0F, c.data().energy() - 1.0F)));
				a.committed = true;
				c.sound(DialSounds.MILKY_RELEASE, c.emission(), 1.0F, pitch(c, 1.0F));
				c.fx(DialNet.FX_MILKY, c.emission(), h.add(0, slope, 0).normalize(), 1.0F);
				c.cooldown(c.type().cooldown);
				c.wear(1);
				return;
			}
			@SuppressWarnings("unchecked")
			List<List<BlockPos>> path = (List<List<BlockPos>>) a.extra;
			int i = t - 2;
			if (path == null || i < 0 || i >= path.size()) {
				return;
			}
			boolean last = i == path.size() - 1;
			for (BlockPos bp : path.get(i)) {
				DialBlocks.placeCloud(c.level(), bp, last ? DialBlocks.CloudShape.END : DialBlocks.CloudShape.SEGMENT, i);
			}
		}
	}

	// ------------------------------------------------------------------ Heat Dial

	/** Joueurs qui profitent de la chaleur du Heat Dial : jusqu'à ce temps de jeu. */
	private static final Map<UUID, Long> HEAT_AURA = new HashMap<>();

	/**
	 * Chaleur douce : cuit un aliment tenu dans l'autre main (chaque cuisson coûte de la chaleur), alimente un fourneau
	 * (clic droit dessus), ou Maj : chaleur autour de soi (10 s : on ne gèle plus, les voisins non plus). Pas une arme.
	 */
	static final class Heat extends Behavior {
		@Override
		public Start press(Ctx c, boolean shift) {
			if (shift) {
				if (c.data().energy() < DialRules.HEAT_AURA) {
					return empty(c);
				}
				return new Start(DialAnim.ACTIVATE, DialRules.HEAT_RELEASE, false, 1, 1.0F, DialData.ACT_RELEASE);
			}
			if (food(c).isEmpty()) {
				c.sound(DialSounds.EMPTY, c.emission(), 0.6F, 1.1F);
				c.message("message.minepiece.dial.heat_nothing");
				return null;
			}
			if (c.data().energy() < DialRules.HEAT_COOK) {
				return empty(c);
			}
			return new Start(DialAnim.ACTIVATE, DialRules.HEAT_RELEASE, false, 0, 1.0F, DialData.ACT_RELEASE);
		}

		@Override
		public void tick(Ctx c, Active a, int t) {
			if (t != DialRules.HEAT_AT) {
				return;
			}
			ServerPlayer p = c.p();
			if (a.start.variant() == 1) {
				HEAT_AURA.put(p.getUUID(), c.now() + DialRules.HEAT_AURA_TICKS);
				c.set(c.data().withEnergy(Math.max(0.0F, c.data().energy() - DialRules.HEAT_AURA)));
				c.sound(DialSounds.HEAT_AURA, p.position().add(0, 1, 0), 0.8F, pitch(c, 1.0F));
				c.fx(DialNet.FX_HEAT_AURA, p.position().add(0, 0.1, 0), new Vec3(0, 1, 0), 1.0F);
			} else {
				ItemStack food = food(c);
				Optional<ItemStack> result = cooked(c.level(), food);
				if (result.isEmpty()) {
					return;
				}
				food.shrink(1);
				ItemStack out = result.get().copy();
				if (!p.getInventory().add(out)) {
					p.drop(out, false, net.minecraft.util.Prediction.SERVER_ONLY);
				}
				c.set(c.data().withEnergy(Math.max(0.0F, c.data().energy() - DialRules.HEAT_COOK)));
				c.sound(DialSounds.HEAT_COOK, c.emission(), 0.9F, pitch(c, 1.0F));
				c.fx(DialNet.FX_HEAT_COOK, c.emission(), p.getLookAngle(), 1.0F);
			}
			a.committed = true;
			c.cooldown(c.type().cooldown);
			c.wear(1);
		}

		/** L'aliment cru tenu dans l'autre main (ou dans une main, si le Dial vient d'un emplacement). */
		private static ItemStack food(Ctx c) {
			Player p = c.p();
			List<ItemStack> candidates = new ArrayList<>(2);
			if (c.src() == DialSource.MAIN_HAND) {
				candidates.add(p.getItemInHand(InteractionHand.OFF_HAND));
			} else if (c.src() == DialSource.OFF_HAND) {
				candidates.add(p.getItemInHand(InteractionHand.MAIN_HAND));
			} else {
				candidates.add(p.getMainHandItem());
				candidates.add(p.getOffhandItem());
			}
			for (ItemStack s : candidates) {
				if (!s.isEmpty() && s.has(DataComponents.FOOD) && cooked(c.level(), s).isPresent()) {
					return s;
				}
			}
			return ItemStack.EMPTY;
		}

		/** Résultat de cuisson (four) d'un aliment, s'il donne un aliment. */
		static Optional<ItemStack> cooked(ServerLevel level, ItemStack food) {
			if (food.isEmpty()) {
				return Optional.empty();
			}
			SingleRecipeInput in = new SingleRecipeInput(food);
			Optional<RecipeHolder<SmeltingRecipe>> r = level.recipeAccess().getRecipeFor(RecipeType.SMELTING, in, level);
			return r.map(h -> h.value().assemble(in)).filter(s -> !s.isEmpty() && s.has(DataComponents.FOOD));
		}
	}

	/** Chaleur du Heat Dial : appelé chaque tick serveur. */
	static void tickAuras(MinecraftServer server) {
		if (HEAT_AURA.isEmpty()) {
			return;
		}
		HEAT_AURA.entrySet().removeIf(e -> {
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			if (p == null || p.level().getGameTime() > e.getValue()) {
				return true;
			}
			for (Player o : p.level().getEntitiesOfClass(Player.class, p.getBoundingBox().inflate(3.0))) {
				o.setTicksFrozen(0);
			}
			if (p.level().getGameTime() % 10 == 0 && p.level() instanceof ServerLevel sl) {
				sl.sendParticles(net.minecraft.core.particles.ParticleTypes.SMALL_FLAME, p.getX(), p.getY() + 0.8, p.getZ(), 3, 0.6, 0.5, 0.6, 0.0);
			}
			return false;
		});
	}

	// ------------------------------------------------------------------ Lamp Dial

	/** Clic droit : allumer / éteindre ; Maj : intensité (faible / maximum). Poser : Maj + clic droit sur un bloc. */
	static final class Lamp extends Behavior {
		@Override
		public Start press(Ctx c, boolean shift) {
			DialData d = c.data();
			int mode;
			if (shift) {
				mode = d.mode() == 1 ? 2 : 1;
			} else {
				mode = d.mode() > 0 ? 0 : 1;
			}
			if (mode > 0 && d.energy() <= 0.0F) {
				c.message("message.minepiece.dial.lamp_empty");
				c.sound(DialSounds.EMPTY, c.emission(), 0.6F, 1.0F);
				return null;
			}
			c.set(d.withMode(mode));
			c.sound(mode > 0 ? DialSounds.LAMP_ON : DialSounds.LAMP_OFF, c.emission(), 0.7F, mode == 2 ? 1.2F : 1.0F);
			c.fx(DialNet.FX_LAMP, c.emission(), c.p().getLookAngle(), mode / 2.0F);
			c.message("message.minepiece.dial.lamp_mode", net.minecraft.network.chat.Component.translatable("dial.minepiece.lamp.mode." + mode));
			return Start.INSTANT;
		}
	}

	// ------------------------------------------------------------------ Tone Dial

	/**
	 * Maj : enregistrer (10 s au plus) les sons DU JEU entendus autour de soi (pas de micro, pas de fichier) ; un nouvel
	 * appui arrête. Clic droit : écouter. L'effacement se règle dans config/minepiece-dials.json (toneEraseOnRecord).
	 */
	static final class Tone extends Behavior {
		@Override
		public Start press(Ctx c, boolean shift) {
			DialRecords.Tone tone = c.stack().getOrDefault(DialComponents.TONE, DialRecords.Tone.EMPTY);
			if (shift) {
				if (!tone.isEmpty() && !DialConfig.get().toneEraseOnRecord) {
					// effacement en deux temps : ce premier appui efface, le suivant enregistre
					c.stack().set(DialComponents.TONE, DialRecords.Tone.EMPTY);
					Dials.changed(c.p(), c.src());
					c.sound(DialSounds.TONE_STOP, c.emission(), 0.7F, 0.8F);
					c.message("message.minepiece.dial.tone_erased");
					return null;
				}
				c.sound(DialSounds.TONE_RECORD, c.emission(), 0.8F, 1.0F);
				c.message("message.minepiece.dial.tone_recording", DialRules.TONE_MAX_TICKS / 20);
				return new Start(DialAnim.HOLD, DialRules.TONE_MAX_TICKS, false, 1, 0.0F, DialData.ACT_RECORD);
			}
			if (tone.isEmpty()) {
				c.sound(DialSounds.EMPTY, c.emission(), 0.6F, 1.0F);
				c.message("message.minepiece.dial.tone_nothing");
				return null;
			}
			return new Start(DialAnim.HOLD, tone.length() + 4, false, 2, 1.0F, DialData.ACT_PLAY);
		}

		@Override
		public void tick(Ctx c, Active a, int t) {
			if (a.start.variant() == 1) {
				if (t == 0) {
					a.extra = DialRecords.Tone.EMPTY;
				}
				return;
			}
			if (t == 0) {
				a.extra = c.stack().getOrDefault(DialComponents.TONE, DialRecords.Tone.EMPTY);
				a.committed = true;
			}
			DialRecords.Tone tone = (DialRecords.Tone) a.extra;
			Vec3 at = c.p().position().add(0, 1.1, 0);
			for (DialRecords.Note n : tone.notes()) {
				if (n.tick() != t) {
					continue;
				}
				Identifier id = Identifier.tryParse(n.sound());
				Optional<Holder.Reference<SoundEvent>> s = id == null ? Optional.empty() : BuiltInRegistries.SOUND_EVENT.get(id);
				if (s.isEmpty() || !allowed(id)) {
					continue;
				}
				c.level().playSound(null, at.x, at.y, at.z, s.get(), SoundSource.PLAYERS, Mth.clamp(n.volume(), 0.05F, 1.0F),
						Mth.clamp(n.pitch(), 0.5F, 2.0F));
			}
			if (t % 6 == 0) {
				c.fx(DialNet.FX_TONE_NOTE, c.emission(), c.p().getLookAngle(), 1.0F);
			}
		}

		@Override
		public void end(Ctx c, Active a, int t, boolean cancelled, boolean present) {
			if (!present) {
				return;
			}
			if (a.start.variant() == 1) {
				DialRecords.Tone rec = a.extra instanceof DialRecords.Tone tr ? tr : DialRecords.Tone.EMPTY;
				rec = new DialRecords.Tone(rec.notes(), Math.max(rec.length(), Math.min(t, DialRules.TONE_MAX_TICKS)));
				c.stack().set(DialComponents.TONE, rec);
				Dials.changed(c.p(), c.src());
				c.sound(DialSounds.TONE_STOP, c.emission(), 0.7F, 1.0F);
				c.message("message.minepiece.dial.tone_saved", rec.notes().size(), String.format(Locale.ROOT, "%.1f", rec.length() / 20.0F));
				c.cooldown(10);
				c.wear(1);
			} else if (a.committed) {
				c.cooldown(c.type().cooldown);
				c.wear(1);
			}
		}

		/** Sons autorisés : ceux du jeu et du mod, jamais la musique ni les sons du Tone Dial lui-même. */
		static boolean allowed(Identifier id) {
			String ns = id.getNamespace();
			String path = id.getPath();
			if (!(ns.equals("minecraft") || ns.equals("minepiece") || ns.equals(DialSounds.NAMESPACE))) {
				return false;
			}
			return !path.startsWith("music") && !path.startsWith("ui.") && !path.contains("tone_") && !path.startsWith("ambient.");
		}

		/** Un son du jeu vient d'être joué (blocs musicaux compris ; disques et musiques exclus par leur nom) : les Tone Dials qui enregistrent à portée l'ajoutent. */
		static void capture(ServerLevel level, Identifier id, SoundSource source, double x, double y, double z, float volume, float pitch) {
			if (id == null || !allowed(id) || source == SoundSource.MUSIC || source == SoundSource.AMBIENT) {
				return;
			}
			long now = level.getGameTime();
			DialRuntime.forEachActive((uuid, a) -> {
				if (a.type != DialType.TONE || a.start.variant() != 1) {
					return;
				}
				Player p = level.getPlayerByUUID(uuid);
				if (p == null || p.distanceToSqr(x, y, z) > DialRules.TONE_HEAR * DialRules.TONE_HEAR) {
					return;
				}
				int tick = a.elapsed(now);
				if (tick < 0 || tick >= DialRules.TONE_MAX_TICKS) {
					return;
				}
				DialRecords.Tone cur = a.extra instanceof DialRecords.Tone tr ? tr : DialRecords.Tone.EMPTY;
				a.extra = cur.with(new DialRecords.Note(id.toString(), source.ordinal(), pitch, Math.min(volume, 1.0F), tick));
			});
		}
	}

	// ------------------------------------------------------------------ Vision Dial

	/**
	 * Clic droit : prend une image (gardée sur l'ordinateur du joueur, jamais envoyée ; sans interface ni discussion) ;
	 * l'objet retient le lieu, la direction, le biome et le moment (aperçu pour tous). Maj : album.
	 */
	static final class Vision extends Behavior {
		@Override
		public Start press(Ctx c, boolean shift) {
			if (shift) {
				ServerPlayNetworking.send(c.p(), new DialNet.AlbumPayload(c.src().ordinal()));
				return Start.INSTANT;
			}
			DialRecords.Vision v = c.stack().getOrDefault(DialComponents.VISION, DialRecords.Vision.EMPTY);
			if (v.shots().size() >= c.type().capacity) {
				c.sound(DialSounds.EMPTY, c.emission(), 0.6F, 1.0F);
				c.message("message.minepiece.dial.vision_full", c.type().capacity);
				return null;
			}
			return new Start(DialAnim.VISION_CAPTURE, DialRules.VISION_RELEASE, false, 0, 1.0F, DialData.ACT_RELEASE);
		}

		@Override
		public void tick(Ctx c, Active a, int t) {
			if (t != DialRules.VISION_AT) {
				return;
			}
			ServerPlayer p = c.p();
			ServerLevel level = c.level();
			BlockPos pos = p.blockPosition();
			String biome = level.getBiome(pos).unwrapKey().map(k -> k.identifier().toString()).orElse("");
			long clock = level.getDefaultClockTime();
			String id = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
			DialRecords.Shot shot = new DialRecords.Shot(id, level.dimension().identifier().toString(), pos.getX(), pos.getY(), pos.getZ(),
					p.getYRot(), p.getXRot(), biome, clock / 24000L, (int) (clock % 24000L), p.getName().getString());
			DialRecords.Vision v = c.stack().getOrDefault(DialComponents.VISION, DialRecords.Vision.EMPTY);
			c.stack().set(DialComponents.VISION, v.with(shot));
			Dials.changed(p, c.src());
			ServerPlayNetworking.send(p, new DialNet.VisionPayload(id));
			a.committed = true;
			c.sound(DialSounds.VISION_CAPTURE, c.emission(), 0.9F, pitch(c, 1.0F));
			c.fx(DialNet.FX_VISION, c.emission(), p.getLookAngle(), 1.0F);
			c.cooldown(c.type().cooldown);
			c.wear(1);
		}
	}
}
