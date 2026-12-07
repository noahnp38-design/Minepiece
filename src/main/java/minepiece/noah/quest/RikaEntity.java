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
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * Rika : la petite fille de Shells Town (sa mère tient un restaurant sur l'avenue). Donneuse des quêtes 5 à 7.
 * Elle attend à son poste sur l'avenue (elle ne se promène pas, pour qu'on la trouve toujours), regarde les joueurs
 * et ne peut pas être blessée (seul /kill l'enlève). Elle réapparaît à son poste si elle manque (StoryPlaces).
 */
public class RikaEntity extends NpcEntity {
	public RikaEntity(EntityType<? extends PathfinderMob> type, Level level) {
		super(type, level);
	}

	@Override
	protected Behavior behavior() {
		return Behavior.PASSIVE;
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 10.0F));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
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
		return stats(20.0, 1.0, 0.0, 0.25, 1.0);
	}
}
