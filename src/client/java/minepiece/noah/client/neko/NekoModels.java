package minepiece.noah.client.neko;

import minepiece.noah.MinePiece;
import net.minecraft.resources.Identifier;

/** Modèles et textures Blockbench du Neko Neko no Mi (rechargés à chaque connexion : une retouche est reprise). */
public final class NekoModels {
	public static final Identifier HYBRID_TEXTURE = MinePiece.id("textures/entity/neko/neko_hybrid.png");
	public static final Identifier LEOPARD_TEXTURE = MinePiece.id("textures/entity/neko/neko_leopard.png");

	private static NekoModel hybrid, leopard;

	private NekoModels() {}

	public static NekoModel hybrid() {
		if (hybrid == null) hybrid = NekoModel.load("neko_hybrid");
		return hybrid;
	}

	public static NekoModel leopard() {
		if (leopard == null) leopard = NekoModel.load("neko_leopard");
		return leopard;
	}

	public static void reload() {
		hybrid = null;
		leopard = null;
	}
}
