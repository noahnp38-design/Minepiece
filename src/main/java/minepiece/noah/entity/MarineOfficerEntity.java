package minepiece.noah.entity;

import minepiece.noah.item.ModItems;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Officier de la Marine : mêmes cibles et même riposte que le Marine (MarineEntity), plus solide, avec son épée de grade.
 * Trois grades, d'après les règles d'uniforme du wiki One Piece (page « Marines », « Rank Insignia ») : à partir
 * d'enseigne, le manteau « Justice » (正義) porté comme une cape sur les épaules ; à partir de lieutenant-commandant, un
 * costume dessous (couleur au choix de l'officier) ; épaulettes dorées pour les hauts grades.
 * <ul>
 *   <li>Lieutenant (大尉) : casquette MARINE, cape Justice, sabre de lieutenant. Mène une patrouille sur trois et garde
 *       le bureau de l'avant-poste.</li>
 *   <li>Commandant (中佐) : costume-cravate sous la cape, rapière de commandant. Officiers du grand navire.</li>
 *   <li>Capitaine (大佐) : cape à épaulettes dorées, sabre de capitaine. Capitaine du grand navire.</li>
 * </ul>
 * Chaque grade a plusieurs tenues (variante tirée à l'apparition, synchronisée et sauvegardée) : voir
 * tools/MakeMarineOfficers.java et le rendu MarineOfficerRenderer.
 */
public class MarineOfficerEntity extends MarineEntity {
	private static final EntityDataAccessor<Integer> DATA_VARIANT = SynchedEntityData.defineId(MarineOfficerEntity.class, EntityDataSerializers.INT);

	/** Les grades : id (textures, oeuf), PV, dégâts de base (l'épée en ajoute), armure, vitesse, recul encaissé, tenues. */
	public enum Rank {
		LIEUTENANT("lieutenant_marine", 60.0, 4.0, 5.0, 0.28, 0.1, 3),
		COMMANDER("commandant_marine", 90.0, 5.0, 7.0, 0.28, 0.25, 3),
		CAPTAIN("capitaine_marine", 120.0, 6.0, 10.0, 0.27, 0.4, 3);

		public final String id;
		final double health, damage, armor, speed, knockback;
		public final int variants;

		Rank(String id, double health, double damage, double armor, double speed, double knockback, int variants) {
			this.id = id;
			this.health = health;
			this.damage = damage;
			this.armor = armor;
			this.speed = speed;
			this.knockback = knockback;
			this.variants = variants;
		}

		public AttributeSupplier.Builder attributes() {
			return Mob.createMobAttributes()
					.add(Attributes.MAX_HEALTH, this.health)
					.add(Attributes.MOVEMENT_SPEED, this.speed)
					.add(Attributes.ATTACK_DAMAGE, this.damage)
					.add(Attributes.ARMOR, this.armor)
					.add(Attributes.KNOCKBACK_RESISTANCE, this.knockback)
					.add(Attributes.FOLLOW_RANGE, 28.0);
		}

		/** L'épée de ce grade. */
		public Item sword() {
			return switch (this) {
				case LIEUTENANT -> ModItems.SABRE_LIEUTENANT;
				case COMMANDER -> ModItems.RAPIERE_COMMANDANT;
				case CAPTAIN -> ModItems.SABRE_CAPITAINE;
			};
		}
	}

	private final Rank rank;

	public MarineOfficerEntity(EntityType<? extends PathfinderMob> type, Level level, Rank rank) {
		super(type, level);
		this.rank = rank;
		this.xpReward = 10 + 8 * rank.ordinal();
		this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(rank.sword()));
		this.setDropChance(EquipmentSlot.MAINHAND, 0.05F);
	}

	public Rank rank() {
		return this.rank;
	}

	public int variant() {
		return this.entityData.get(DATA_VARIANT);
	}

	public void setVariant(int variant) {
		this.entityData.set(DATA_VARIANT, Mth.clamp(variant, 0, this.rank.variants - 1));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_VARIANT, 0);
	}

	/** Un officier charge un peu plus vite que ses hommes. */
	@Override
	protected void addAttackGoal() {
		this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.2, true));
	}

	@Override
	public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, SpawnGroupData groupData) {
		SpawnGroupData data = super.finalizeSpawn(level, difficulty, reason, groupData);
		setVariant(this.random.nextInt(this.rank.variants));
		return data;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		out.putInt("Variant", variant());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		setVariant(in.getIntOr("Variant", 0));
	}
}
