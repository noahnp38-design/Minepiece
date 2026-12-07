package minepiece.noah.annexe.world;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/**
 * Les six structures secondaires : identifiant (structure minepiece:&lt;id&gt;), emprise locale du modèle (avant rotation,
 * y = 0 au niveau où l'on marche), bas de la boîte de génération (boxMinY : le terrain est aplani à ce niveau pour les
 * structures posées au sol, voir terrain_adaptation dans worldgen/structure/&lt;id&gt;.json) et le modèle.
 */
public enum AnnexeKind implements StringRepresentable {
	PIRATE_CAMP("camp_pirate", -14, 14, -8, 18, -14, 14, 0),
	SHIPWRECK("epave", -19, 19, -8, 16, -13, 13, -8),
	MARINE_OUTPOST("avant_poste_marine", -15, 15, -8, 27, -15, 15, 0),
	TREASURE_CAVE("grotte_tresor", -8, 31, -24, 10, -11, 11, -24),
	RUINS("ruines_poneglyphe", -15, 15, -12, 16, -15, 15, 0),
	BOUNTY_DEN("repaire_chasseurs", -13, 13, -8, 18, -13, 13, 0);

	public static final Codec<AnnexeKind> CODEC = StringRepresentable.fromEnum(AnnexeKind::values);

	public final String id;
	public final int minX, maxX, minY, maxY, minZ, maxZ, boxMinY;

	AnnexeKind(String id, int minX, int maxX, int minY, int maxY, int minZ, int maxZ, int boxMinY) {
		this.id = id;
		this.minX = minX;
		this.maxX = maxX;
		this.minY = minY;
		this.maxY = maxY;
		this.minZ = minZ;
		this.maxZ = maxZ;
		this.boxMinY = boxMinY;
	}

	@Override
	public String getSerializedName() {
		return id;
	}

	public static AnnexeKind byId(String id) {
		for (AnnexeKind k : values()) {
			if (k.id.equals(id)) return k;
		}
		return PIRATE_CAMP;
	}

	AnnexeModel build(long seed, int variant) {
		return switch (this) {
			case PIRATE_CAMP -> new PirateCampModel(seed, variant);
			case SHIPWRECK -> new ShipwreckModel(seed, variant);
			case MARINE_OUTPOST -> new MarineOutpostModel(seed, variant);
			case TREASURE_CAVE -> new TreasureCaveModel(seed, variant);
			case RUINS -> new RuinsModel(seed, variant);
			case BOUNTY_DEN -> new BountyDenModel(seed, variant);
		};
	}
}
