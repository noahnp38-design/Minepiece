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
 * Tetsu : le forgeron du village de départ (personnage original). Il vend un sabre d'abordage (Shop) dans sa forge,
 * une maison du village aménagée par VillageBuilder. Il reste à son enclume (il ne se promène pas, pour qu'on le
 * trouve toujours), regarde les joueurs et ne peut pas être blessé (seul /kill l'enlève).
 */
public class ForgeronEntity extends NpcEntity {
	public ForgeronEntity(EntityType<? extends PathfinderMob> type, Level level) {
		super(type, level);
	}

	@Override
	protected Behavior behavior() {
		return Behavior.PASSIVE;
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		// pas de regard au hasard : derrière son enclume, il reste tourné vers l'entrée et ne suit des yeux que les clients
		this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 6.0F));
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
		return stats(30.0, 1.0, 0.0, 0.25, 1.0);
	}
}
