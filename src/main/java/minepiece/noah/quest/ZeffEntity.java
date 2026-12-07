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
 * Zeff « au pied rouge » : chef du Baratie, ancien capitaine pirate, maître de Sanji. Il enseigne la Jambe Noire à qui
 * réussit son épreuve (ZeffTrial : 10 ennemis vaincus à coups de pied, mains vides). Il se tient derrière le comptoir du
 * bar du Baratie (BaratieZeff le pose et le remet en place s'il manque), ne se promène pas, regarde les clients et ne peut
 * pas être blessé (seul /kill l'enlève).
 */
public class ZeffEntity extends NpcEntity {
	public ZeffEntity(EntityType<? extends PathfinderMob> type, Level level) {
		super(type, level);
	}

	@Override
	protected Behavior behavior() {
		return Behavior.PASSIVE;
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		// derrière son comptoir, tourné vers la salle : il ne suit des yeux que les clients proches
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
