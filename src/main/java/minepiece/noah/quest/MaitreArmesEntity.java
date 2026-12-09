package minepiece.noah.quest;

import minepiece.noah.entity.NpcEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * Kenji, le maître d'armes du village de départ (personnage original du mod). Il enseigne le style Épéiste à qui réussit
 * son épreuve (SwordsmanTrial : 10 ennemis vaincus au sabre). Il se tient au fond de son dojo, une maison du village
 * aménagée par VillageBuilder, face à la porte ; il ne se promène pas (on le trouve toujours), regarde les joueurs et ne
 * peut pas être blessé (seul /kill l'enlève).
 */
public class MaitreArmesEntity extends NpcEntity {
	public MaitreArmesEntity(EntityType<? extends PathfinderMob> type, Level level) {
		super(type, level);
	}

	@Override
	protected Behavior behavior() {
		return Behavior.PASSIVE;
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		// au fond du dojo, tourné vers l'entrée : il ne suit des yeux que les élèves proches
		this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && super.hurtServer(level, source, amount);
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return stats(40.0, 1.0, 0.0, 0.25, 1.0);
	}
}
