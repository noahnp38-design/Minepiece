package minepiece.noah.entity;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * PNJ / boss « skin » d'East Blue (rendu : NpcRenderer, modèles : NpcModels, textures : tools/MakeNpcSkins.java).
 * Trois comportements :
 *  - HOSTILE (pirates : Alvida, Arlong, Don Krieg, Baggy) : attaquent les joueurs à vue et ripostent ;
 *  - MARINE (Smoker, Tashigi) : neutres envers les joueurs (ripostent si on les frappe), chassent les monstres ;
 *  - PASSIVE (Makino) : ne se bat pas, s'enfuit quand on la frappe.
 * Tous sont persistants. Oeufs d'apparition ou /summon minepiece:&lt;nom&gt;.
 */
public abstract class NpcEntity extends PathfinderMob {
	public enum Behavior { HOSTILE, MARINE, PASSIVE }

	protected NpcEntity(EntityType<? extends PathfinderMob> type, Level level) {
		super(type, level);
		this.setPersistenceRequired();
		this.xpReward = this.behavior() == Behavior.PASSIVE ? 5 : 60;
	}

	/** Appelé pendant la construction (registerGoals) : ne dépend d'aucun champ. */
	protected abstract Behavior behavior();

	/** Vitesse de poursuite en combat (multiplicateur). */
	protected double chaseSpeed() {
		return 1.1;
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		Behavior b = this.behavior();
		if (b == Behavior.PASSIVE) {
			this.goalSelector.addGoal(1, new PanicGoal(this, 1.4));
		} else {
			this.goalSelector.addGoal(2, new MeleeAttackGoal(this, this.chaseSpeed(), true));
		}
		this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.7));
		this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 10.0F));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
		if (b != Behavior.PASSIVE) this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		if (b == Behavior.HOSTILE) this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		if (b == Behavior.MARINE) this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Monster.class, true));
	}

	protected static AttributeSupplier.Builder stats(double health, double damage, double armor, double speed, double knockbackResistance) {
		return Mob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, health)
				.add(Attributes.ATTACK_DAMAGE, damage)
				.add(Attributes.ARMOR, armor)
				.add(Attributes.MOVEMENT_SPEED, speed)
				.add(Attributes.KNOCKBACK_RESISTANCE, knockbackResistance)
				.add(Attributes.FOLLOW_RANGE, 32.0);
	}

	// ------------------------------------------------------------------ les personnages

	/** Alvida « à la massue de fer » : capitaine pirate d'East Blue. */
	public static class Alvida extends NpcEntity {
		public Alvida(EntityType<? extends PathfinderMob> type, Level level) {
			super(type, level);
		}

		@Override
		protected Behavior behavior() {
			return Behavior.HOSTILE;
		}

		public static AttributeSupplier.Builder createAttributes() {
			return stats(160.0, 11.0, 6.0, 0.25, 0.5);
		}
	}

	/** Arlong « la Scie » : homme-poisson, capitaine de l'équipage d'Arlong, armé du Kiribachi. */
	public static class Arlong extends NpcEntity {
		public Arlong(EntityType<? extends PathfinderMob> type, Level level) {
			super(type, level);
		}

		@Override
		protected Behavior behavior() {
			return Behavior.HOSTILE;
		}

		@Override
		protected double chaseSpeed() {
			return 1.2;
		}

		public static AttributeSupplier.Builder createAttributes() {
			return stats(320.0, 18.0, 10.0, 0.3, 0.7);
		}
	}

	/** Don Krieg : amiral de la flotte pirate, cuirasse d'acier wootz, bouclier et grande lance. */
	public static class Krieg extends NpcEntity {
		public Krieg(EntityType<? extends PathfinderMob> type, Level level) {
			super(type, level);
		}

		@Override
		protected Behavior behavior() {
			return Behavior.HOSTILE;
		}

		public static AttributeSupplier.Builder createAttributes() {
			return stats(360.0, 16.0, 20.0, 0.25, 0.85);
		}
	}

	/** Capitaine Smoker « le Chasseur blanc » : logia de la fumée, jitte en granit marin. Laisse traîner de la fumée. */
	public static class Smoker extends NpcEntity {
		public Smoker(EntityType<? extends PathfinderMob> type, Level level) {
			super(type, level);
		}

		@Override
		protected Behavior behavior() {
			return Behavior.MARINE;
		}

		@Override
		protected double chaseSpeed() {
			return 1.2;
		}

		public static AttributeSupplier.Builder createAttributes() {
			return stats(300.0, 16.0, 10.0, 0.3, 0.7);
		}

		@Override
		public void aiStep() {
			super.aiStep();
			if (this.level().isClientSide()) {
				var r = this.getRandom();
				float s = this.getScale();
				// fumée des deux cigares
				if (r.nextInt(4) == 0) {
					double yaw = this.yHeadRot * Mth.DEG_TO_RAD;
					double fx = -Mth.sin((float) yaw) * 0.45, fz = Mth.cos((float) yaw) * 0.45;
					this.level().addParticle(ParticleTypes.SMOKE, this.getX() + fx, this.getEyeY() - 0.15 * s, this.getZ() + fz,
							0.0, 0.03, 0.0);
				}
				// volutes autour des jambes quand il bouge ou se bat (logia de la fumée)
				boolean active = this.getDeltaMovement().horizontalDistanceSqr() > 1.0E-3 || this.getTarget() != null;
				if (active && r.nextInt(2) == 0) {
					this.level().addParticle(ParticleTypes.WHITE_SMOKE, this.getRandomX(0.6), this.getY() + r.nextDouble() * 0.8,
							this.getRandomZ(0.6), 0.0, 0.02, 0.0);
				}
			}
		}
	}

	/** Tashigi : sergent-chef de la Marine, sabreuse armée de Shigure. */
	public static class Tashigi extends NpcEntity {
		public Tashigi(EntityType<? extends PathfinderMob> type, Level level) {
			super(type, level);
		}

		@Override
		protected Behavior behavior() {
			return Behavior.MARINE;
		}

		@Override
		protected double chaseSpeed() {
			return 1.25;
		}

		public static AttributeSupplier.Builder createAttributes() {
			return stats(140.0, 11.0, 6.0, 0.32, 0.3);
		}
	}

	/** Makino : la gérante du bar du village de Fuchsia. Pacifique. */
	public static class Makino extends NpcEntity {
		public Makino(EntityType<? extends PathfinderMob> type, Level level) {
			super(type, level);
		}

		@Override
		protected Behavior behavior() {
			return Behavior.PASSIVE;
		}

		public static AttributeSupplier.Builder createAttributes() {
			return stats(20.0, 1.0, 0.0, 0.3, 0.0);
		}
	}
}
