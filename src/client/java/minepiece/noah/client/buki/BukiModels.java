package minepiece.noah.client.buki;

import minepiece.noah.ability.buki.BukiAbilities;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * Buki Buki no Mi : les armes en 3D, d'après les images de l'anime (wiki One Piece) :
 *  - jambe-revolver (Revolver Leg) : barillet cannelé au genou, long canon octogonal, guidon, bouche noire, acier bleuté ;
 *  - jambe-Gatling (Gatling Girl, couverture du tome 70) : carter vert olive cerclé, caisse de munitions, six canons qui
 *    tournent (maillage à part : GATLING_BARRELS) ;
 *  - lame d'Espada Girl : immense lame courbe blanche aux bandes grises, dos noir au bord ondulé, biseau clair, ceinture
 *    de cuir rivetée avec un joyau violet en œil, et la jupe bordeaux à volant blanc en garde (les jambes font la poignée) ;
 *  - missile (Missile Girl) : corps noir acier, ogive noire brillante, bandeau bordeaux et volant blanc, grands ailerons
 *    pourpres, tuyère qui rougeoie ;
 *  - éclats (le corps qui se reforme) et douilles de la Gatling.
 * Repère des armes de jambe : +Y le long de la jambe (de la hanche vers la bouche du canon), -Z l'avant de la jambe,
 * l'extérieur de la jambe droite vers -X. Lame : +Y vers la pointe, +Z le tranchant (avant), X l'épaisseur.
 * Missile : +Y vers l'ogive, centre au milieu du corps.
 */
final class BukiModels {
	static final int GUN = 0x3E4552, GUN_DARK = 0x252932, GUN_LIGHT = 0x77818F, HOLE = 0x040405;
	static final int OLIVE = 0x5F6C3B, OLIVE_DARK = 0x394124, BARREL = 0x4A5141, BRASS = 0xD0A443;
	static final int BLADE_WHITE = 0xF3F4F7, BLADE_STRIPE = 0xC6CCD6, BLADE_BEVEL = 0xDCE6F4, BLADE_DARK = 0x1A1B26;
	static final int LEATHER = 0x7A4A24, LEATHER_DARK = 0x4E2E14, RIVET = 0xE2BC50, GEM = 0x8E3ED0, GEM_DARK = 0x2A0E40;
	static final int DRESS = 0x6C1A32, FRILL = 0xF4F1EA;
	static final int MISSILE_BODY = 0x2B2E37, MISSILE_NOSE = 0x15161C, FIN = 0xA0182A, NOZZLE = 0x3C3D44, FLAME = 0xFFB848;

	/** Longueur d'une lame complète (blocs), comme le serveur. */
	static final float BLADE_LEN = (float) BukiAbilities.BLADE_LEN;
	/** Lame : nombre de sections (pour couper ce qui touche la caméra en vue à la 1re personne). */
	static final int BLADE_STATIONS = 30;

	static final BukiMesh REVOLVER = revolver();
	static final BukiMesh GATLING_BODY = gatlingBody();
	static final BukiMesh GATLING_BARRELS = gatlingBarrels();
	static final BukiMesh BLADE = blade();
	static final BukiMesh GUARD = guard();
	static final BukiMesh MISSILE = missile();
	static final BukiMesh[] SHARDS = {shard(GUN, 0), shard(FIN, 1), shard(DRESS, 2), shard(MISSILE_BODY, 1), shard(FRILL, 2)};
	static final BukiMesh CASING = casing();

	private BukiModels() {}

	// ================================================================== jambe-revolver

	private static BukiMesh revolver() {
		BukiMesh.Builder b = new BukiMesh.Builder();
		float oct = Mth.PI / 8;
		// un gros canon, comme dans l'anime (plus épais que la jambe) : tout est élargi autour de l'axe
		b.scale(1.3F, 1.0F, 1.3F);
		// manchon du genou (la jambe raccourcie s'arrête à 0,34)
		b.color(GUN_DARK, BukiMesh.METAL).lathe(new float[][] {{0.13F, 0.29F}, {0.155F, 0.31F}, {0.155F, 0.37F}}, 8, oct, true, true);
		// carcasse
		b.color(GUN, BukiMesh.METAL).box(-0.125F, 0.35F, -0.135F, 0.125F, 0.41F, 0.15F);
		// chien (dessus, vers l'arrière) et pontet (dessous)
		b.color(GUN_DARK, BukiMesh.METAL).box(-0.03F, 0.29F, -0.21F, 0.03F, 0.37F, -0.12F);
		b.color(GUN_DARK, BukiMesh.METAL).box(-0.025F, 0.33F, 0.15F, 0.025F, 0.40F, 0.23F);
		// barillet cannelé
		b.color(GUN, BukiMesh.METAL).lathe(new float[][] {{0.125F, 0.39F}, {0.172F, 0.415F}, {0.172F, 0.575F}, {0.125F, 0.60F}}, 14, 0, false, true);
		for (int k = 0; k < 6; k++) {
			b.push().rotY(k * Mth.TWO_PI / 6 + 0.26F);
			b.color(GUN_DARK, BukiMesh.METAL).box(-0.022F, 0.43F, 0.158F, 0.022F, 0.56F, 0.18F);
			b.pop();
		}
		// canon octogonal, bague de bouche, guidon, baguette sous le canon
		b.color(GUN, BukiMesh.METAL).lathe(new float[][] {{0.086F, 0.59F}, {0.086F, 1.17F}}, 8, oct, true, false);
		b.color(GUN_DARK, BukiMesh.METAL).lathe(new float[][] {{0.1F, 1.165F}, {0.1F, 1.245F}}, 8, oct, true, true);
		b.color(GUN_LIGHT, BukiMesh.METAL).lathe(new float[][] {{0.092F, 0.6F}, {0.092F, 0.64F}}, 8, oct, true, true);
		b.color(GUN_DARK, BukiMesh.METAL).box(-0.013F, 1.08F, -0.15F, 0.013F, 1.18F, -0.085F);
		b.color(GUN_DARK, BukiMesh.METAL).box(-0.02F, 0.62F, 0.075F, 0.02F, 1.04F, 0.125F);
		b.color(HOLE, BukiMesh.GLOW).disc(0.048F, 1.2465F, 10, 0, true);
		return b.build();
	}

	// ================================================================== jambe-Gatling

	private static BukiMesh gatlingBody() {
		BukiMesh.Builder b = new BukiMesh.Builder();
		// carter vert olive (du genou au départ des canons)
		b.color(OLIVE_DARK, BukiMesh.METAL).lathe(new float[][] {{0.13F, 0.27F}, {0.16F, 0.30F}, {0.16F, 0.34F}}, 12, 0, false, true);
		b.color(OLIVE, BukiMesh.METAL).lathe(new float[][] {{0.16F, 0.33F}, {0.205F, 0.36F}, {0.212F, 0.42F}, {0.212F, 0.55F}, {0.17F, 0.60F}},
				16, 0, false, true);
		// cerclages
		b.color(OLIVE_DARK, BukiMesh.METAL).lathe(new float[][] {{0.222F, 0.375F}, {0.222F, 0.405F}}, 16, 0, false, true);
		b.color(OLIVE_DARK, BukiMesh.METAL).lathe(new float[][] {{0.222F, 0.515F}, {0.222F, 0.545F}}, 16, 0, false, true);
		// caisse de munitions sur l'extérieur de la jambe, bande de cartouches
		b.color(OLIVE_DARK, BukiMesh.METAL).box(-0.38F, 0.35F, -0.11F, -0.2F, 0.55F, 0.11F);
		b.color(OLIVE, BukiMesh.METAL).box(-0.395F, 0.37F, -0.09F, -0.375F, 0.53F, 0.09F);
		for (int k = 0; k < 5; k++) {
			float y = 0.39F + k * 0.032F;
			b.color(BRASS, BukiMesh.METAL).box(-0.23F, y, -0.05F, -0.19F, y + 0.022F, 0.05F);
		}
		// poignée de transport sur le dessus
		b.color(OLIVE_DARK, BukiMesh.METAL).box(-0.025F, 0.38F, -0.31F, 0.025F, 0.42F, -0.21F);
		b.color(OLIVE_DARK, BukiMesh.METAL).box(-0.025F, 0.38F, -0.31F, 0.025F, 0.56F, -0.27F);
		b.color(OLIVE_DARK, BukiMesh.METAL).box(-0.025F, 0.52F, -0.31F, 0.025F, 0.56F, -0.21F);
		return b.build();
	}

	/** Les six canons, leurs colliers et l'axe : tournent ensemble autour de +Y. */
	private static BukiMesh gatlingBarrels() {
		BukiMesh.Builder b = new BukiMesh.Builder();
		b.color(OLIVE_DARK, BukiMesh.METAL).cylinder(0.045F, 0.58F, 1.37F, 8, false);
		for (int k = 0; k < 6; k++) {
			float a = k * Mth.TWO_PI / 6;
			b.push().translate(Mth.cos(a) * 0.112F, 0, Mth.sin(a) * 0.112F);
			b.color(BARREL, BukiMesh.METAL).cylinder(0.04F, 0.58F, 1.44F, 8, false);
			b.color(HOLE, BukiMesh.GLOW).disc(0.024F, 1.4415F, 8, 0, true);
			b.pop();
		}
		b.color(OLIVE_DARK, BukiMesh.METAL).lathe(new float[][] {{0.175F, 0.84F}, {0.175F, 0.89F}}, 16, 0, false, true);
		b.color(OLIVE, BukiMesh.METAL).lathe(new float[][] {{0.17F, 1.29F}, {0.17F, 1.335F}}, 16, 0, false, true);
		return b.build();
	}

	// ================================================================== lame d'Espada Girl

	/** Largeur de la lame (du dos au tranchant) à la fraction s de sa longueur. */
	static float bladeWidth(float s) {
		if (s < 0.62F) {
			float k = s / 0.62F;
			return 0.52F + 0.98F * Mth.sin(k * Mth.HALF_PI);
		}
		float k = (s - 0.62F) / 0.38F;
		return 1.5F * (1.0F - (float) Math.pow(k, 1.7));
	}

	/** Axe de la lame : monte puis se recourbe vers l'arrière à la pointe (le tranchant convexe est devant). */
	static Vector3f bladeAxis(float s) {
		return new Vector3f(0, BLADE_LEN * s, -0.95F * s * s);
	}

	private static BukiMesh blade() {
		BukiMesh.Builder b = new BukiMesh.Builder();
		int n = BLADE_STATIONS;
		// rangées : 0 dos, 1 limite ondulée du noir, 2 arête du biseau, 3 tranchant ; deux faces (+X, -X)
		Vector3f[][] pp = new Vector3f[n + 1][4], pm = new Vector3f[n + 1][4];
		for (int i = 0; i <= n; i++) {
			float s = i / (float) n;
			Vector3f c = bladeAxis(s);
			Vector3f t = new Vector3f(bladeAxis(Math.min(1, s + 0.01F))).sub(bladeAxis(Math.max(0, s - 0.01F))).normalize();
			Vector3f nz = new Vector3f(0, -t.z, t.y);   // vers le tranchant
			float w = Math.max(0.0F, bladeWidth(s));
			float thick = 0.34F * (1.0F - 0.6F * s) * (s > 0.92F ? (1.0F - s) / 0.08F * 0.7F + 0.3F : 1.0F);
			float wave = 0.3F + 0.07F * Mth.sin(s * 26.0F) + 0.04F * Mth.sin(s * 61.0F + 1.0F);
			float[] frac = {0.0F, wave, 0.52F, 1.0F};
			float[] th = {thick, thick, thick * 0.9F, 0.012F};
			for (int r = 0; r < 4; r++) {
				Vector3f q = new Vector3f(c).add(new Vector3f(nz).mul(w * (frac[r] - 0.38F)));
				pp[i][r] = new Vector3f(th[r] * 0.5F, q.y, q.z);
				pm[i][r] = new Vector3f(-th[r] * 0.5F, q.y, q.z);
			}
		}
		Vector3f px = new Vector3f(1, 0, 0), mx = new Vector3f(-1, 0, 0);
		for (int i = 0; i < n; i++) {
			float s = (i + 0.5F) / n;
			boolean stripe = (i / 2) % 3 == 1 && s > 0.06F;
			for (int side = 0; side < 2; side++) {
				Vector3f[][] p = side == 0 ? pp : pm;
				Vector3f out = side == 0 ? px : mx;
				b.color(BLADE_DARK, BukiMesh.METAL).face(p[i][0], p[i + 1][0], p[i + 1][1], p[i][1], out);
				b.color(stripe ? BLADE_STRIPE : BLADE_WHITE, BukiMesh.METAL).face(p[i][1], p[i + 1][1], p[i + 1][2], p[i][2], out);
				b.color(stripe ? BukiMesh.mix(BLADE_BEVEL, BLADE_STRIPE, 0.6F) : BLADE_BEVEL, BukiMesh.METAL)
						.face(p[i][2], p[i + 1][2], p[i + 1][3], p[i][3], new Vector3f(out).add(0, 0, 0.6F));
			}
			Vector3f back = new Vector3f(pp[i][0]).sub(pp[i][3]).normalize();
			b.color(BLADE_DARK, BukiMesh.METAL).face(pm[i][0], pm[i + 1][0], pp[i + 1][0], pp[i][0], back);
			b.color(BLADE_BEVEL, BukiMesh.METAL).face(pp[i][3], pp[i + 1][3], pm[i + 1][3], pm[i][3], new Vector3f(back).negate());
		}
		// fond de la lame (caché dans la ceinture)
		Vector3f down = new Vector3f(0, -1, 0);
		for (int r = 0; r < 3; r++) {
			b.color(BLADE_DARK, BukiMesh.METAL).face(pp[0][r], pp[0][r + 1], pm[0][r + 1], pm[0][r], down);
		}
		// ceinture de cuir autour de la base de la lame, rivets dorés, joyau violet en forme d'œil
		float w0 = bladeWidth(0.05F), t0 = 0.34F * 0.97F;
		float zc = bladeAxis(0.05F).z + w0 * (0.5F - 0.38F);
		b.push().translate(0, 0, zc).scale(t0 * 0.5F + 0.05F, 1, w0 * 0.5F + 0.05F);
		b.color(LEATHER, BukiMesh.MATTE).lathe(new float[][] {{1, 0.12F}, {1.08F, 0.14F}, {1.08F, 0.36F}, {1, 0.38F}}, 18, 0, false, false);
		b.pop();
		float xr = (t0 * 0.5F + 0.05F) * 1.08F, zr = (w0 * 0.5F + 0.05F) * 1.08F;
		for (int k = 0; k < 6; k++) {
			float dz = (-0.42F + k * 0.17F) * w0;
			if (Math.abs(dz) < 0.12F) {
				continue;   // la place du joyau
			}
			float z = zc + dz;
			float x = xr * (float) Math.sqrt(Math.max(0, 1 - dz * dz / (zr * zr)));
			b.color(RIVET, BukiMesh.METAL).box(x - 0.015F, 0.235F, z - 0.025F, x + 0.022F, 0.265F, z + 0.025F);
			b.color(RIVET, BukiMesh.METAL).box(-x - 0.022F, 0.235F, z - 0.025F, -x + 0.015F, 0.265F, z + 0.025F);
		}
		for (float sx : new float[] {1, -1}) {
			float x = sx * (xr - 0.005F);
			b.push().translate(x, 0.25F, zc).rotZ(-sx * Mth.HALF_PI).scale(1.0F, 1.0F, 1.7F);
			b.color(RIVET, BukiMesh.METAL).lathe(new float[][] {{0.0F, -0.01F}, {0.1F, 0.0F}, {0.1F, 0.03F}}, 10, 0, true, false);
			b.color(GEM, BukiMesh.METAL).lathe(new float[][] {{0.085F, 0.03F}, {0.06F, 0.07F}, {0.0F, 0.085F}}, 10, 0, false, false);
			b.pop();
			b.color(GEM_DARK, BukiMesh.GLOW).box(x + sx * 0.08F - 0.012F, 0.225F, zc - 0.012F, x + sx * 0.08F + 0.012F, 0.275F, zc + 0.012F);
		}
		return b.build();
	}

	/** Garde : la jupe bordeaux et son volant blanc, autour de la taille (sous la lame). */
	private static BukiMesh guard() {
		BukiMesh.Builder b = new BukiMesh.Builder();
		b.color(DRESS, BukiMesh.MATTE).lathe(new float[][] {{0.5F, -0.3F}, {0.42F, -0.16F}, {0.34F, -0.02F}, {0.29F, 0.06F}}, 16, 0, false, true);
		b.color(FRILL, BukiMesh.MATTE).lathe(new float[][] {{0.58F, -0.38F}, {0.53F, -0.3F}, {0.49F, -0.27F}}, 16, 0.1F, true, false);
		for (int k = 0; k < 16; k++) {
			b.push().rotY(k * Mth.TWO_PI / 16);
			b.color(FRILL, BukiMesh.MATTE).box(0.5F, -0.43F, -0.05F, 0.6F, -0.36F, 0.05F);
			b.pop();
		}
		return b.build();
	}

	// ================================================================== missile

	private static BukiMesh missile() {
		BukiMesh.Builder b = new BukiMesh.Builder();
		b.color(NOZZLE, BukiMesh.METAL).lathe(new float[][] {{0.32F, -1.78F}, {0.42F, -1.62F}, {0.5F, -1.46F}}, 18, 0, false, false);
		b.color(FLAME, BukiMesh.GLOW).disc(0.31F, -1.775F, 18, 0, false);
		b.color(MISSILE_BODY, BukiMesh.METAL).lathe(new float[][] {{0.5F, -1.47F}, {0.555F, -1.3F}, {0.555F, 0.55F}}, 20, 0, false, false);
		b.color(MISSILE_NOSE, BukiMesh.METAL).lathe(new float[][] {{0.555F, 0.54F}, {0.53F, 0.8F}, {0.47F, 1.06F}, {0.37F, 1.32F},
				{0.22F, 1.56F}, {0.0F, 1.74F}}, 20, 0, false, false);
		// bandeau bordeaux et volant blanc (la robe de Baby 5)
		b.color(DRESS, BukiMesh.MATTE).lathe(new float[][] {{0.565F, -0.16F}, {0.565F, 0.22F}}, 20, 0, false, false);
		b.color(FRILL, BukiMesh.MATTE).lathe(new float[][] {{0.6F, 0.2F}, {0.62F, 0.26F}, {0.565F, 0.33F}}, 20, 0.15F, true, false);
		b.color(FRILL, BukiMesh.MATTE).lathe(new float[][] {{0.565F, -0.24F}, {0.6F, -0.2F}, {0.6F, -0.15F}}, 20, 0.15F, true, false);
		// bagues d'acier
		b.color(GUN_LIGHT, BukiMesh.METAL).lathe(new float[][] {{0.568F, -1.12F}, {0.568F, -1.06F}}, 20, 0, false, false);
		b.color(GUN_LIGHT, BukiMesh.METAL).lathe(new float[][] {{0.568F, 0.5F}, {0.568F, 0.56F}}, 20, 0, false, false);
		// grands ailerons pourpres (en X) et petits ailerons avant
		for (int k = 0; k < 4; k++) {
			b.push().rotY(Mth.PI / 4 + k * Mth.HALF_PI);
			fin(b, 0.5F, -1.55F, -0.45F, 1.32F, -1.72F, -1.3F, 0.055F);
			b.pop();
			b.push().rotY(k * Mth.HALF_PI);
			fin(b, 0.53F, 0.6F, 0.95F, 0.82F, 0.62F, 0.74F, 0.04F);
			b.pop();
		}
		return b.build();
	}

	/** Aileron plat dans le plan (x, y) : racine de y0 à y1 au rayon r0, bout de y2 à y3 au rayon r1, épaisseur th. */
	private static void fin(BukiMesh.Builder b, float r0, float y0, float y1, float r1, float y2, float y3, float th) {
		float h = th * 0.5F;
		Vector3f[] f = {new Vector3f(r0, y0, h), new Vector3f(r0, y1, h), new Vector3f(r1, y3, h), new Vector3f(r1, y2, h)};
		Vector3f[] k = {new Vector3f(r0, y0, -h), new Vector3f(r0, y1, -h), new Vector3f(r1, y3, -h), new Vector3f(r1, y2, -h)};
		b.color(FIN, BukiMesh.METAL).face(f[0], f[1], f[2], f[3], new Vector3f(0, 0, 1));
		b.color(FIN, BukiMesh.METAL).face(k[0], k[1], k[2], k[3], new Vector3f(0, 0, -1));
		for (int i = 0; i < 4; i++) {
			int j = (i + 1) % 4;
			Vector3f mid = new Vector3f(f[i]).add(f[j]).mul(0.5F);
			Vector3f out = new Vector3f(mid.x - (r0 + r1) * 0.5F, mid.y - (y0 + y1 + y2 + y3) * 0.25F, 0);
			b.color(BukiMesh.scale(FIN, 0.6F), BukiMesh.METAL).face(f[i], f[j], k[j], k[i], out);
		}
	}

	// ================================================================== éclats, douilles

	private static BukiMesh shard(int color, int shape) {
		BukiMesh.Builder b = new BukiMesh.Builder();
		byte mat = color == DRESS || color == FRILL ? BukiMesh.MATTE : BukiMesh.METAL;
		b.color(color, mat);
		switch (shape) {
			case 0 -> b.box(-0.14F, -0.06F, -0.1F, 0.14F, 0.06F, 0.1F);
			case 1 -> {
				Vector3f a = new Vector3f(0, 0.22F, 0), c1 = new Vector3f(0.12F, -0.1F, 0.06F), c2 = new Vector3f(-0.12F, -0.1F, 0.06F),
						c3 = new Vector3f(0, -0.1F, -0.12F);
				Vector3f mid = new Vector3f(0, 0, 0);
				b.faceTri(a, c1, c2, new Vector3f(a).add(c1).add(c2).sub(mid));
				b.faceTri(a, c2, c3, new Vector3f(a).add(c2).add(c3).sub(mid));
				b.faceTri(a, c3, c1, new Vector3f(a).add(c3).add(c1).sub(mid));
				b.faceTri(c1, c3, c2, new Vector3f(0, -1, 0));
			}
			default -> b.box(-0.16F, -0.02F, -0.12F, 0.16F, 0.02F, 0.12F);
		}
		return b.build();
	}

	private static BukiMesh casing() {
		BukiMesh.Builder b = new BukiMesh.Builder();
		b.color(BRASS, BukiMesh.METAL).cylinder(0.022F, -0.045F, 0.045F, 6, true);
		return b.build();
	}
}
