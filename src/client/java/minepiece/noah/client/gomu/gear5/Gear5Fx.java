package minepiece.noah.client.gomu.gear5;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.gomu.gear5.Gear5;
import minepiece.noah.ability.gomu.gear5.Gear5Config;
import minepiece.noah.ability.gomu.gear5.Gear5EventPayload;
import minepiece.noah.ability.gomu.gear5.Gear5Sounds;
import minepiece.noah.ability.gomu.gear5.Gear5State;
import minepiece.noah.ability.gomu.gear5.Gear5Timeline;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.client.haki.lightning.HakiLightningRenderer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Effets 3D du Gear 5 (vus par tous) : rubans de vapeur en voxels qui suivent le corps avec inertie, lueur et étincelles,
 * vagues blanches de l'éveil, bouffées de vapeur, anneaux de choc, et les techniques : poings de la Dawn Gatling et bras
 * géant du Bajrang Gun (avec la vraie peau du joueur), éclair tenu puis lancé du Kaminari, tapis de terrain du bouclier
 * (texture du vrai bloc de surface). Les particules ne sont qu'un complément.
 */
public final class Gear5Fx {
	private Gear5Fx() {}

	static final Identifier STEAM = MinePiece.id("textures/fx/gear5/steam.png");
	/** Lueur ronde et douce (rendu additif) : halo du corps, étincelles. */
	static final Identifier GLOW = MinePiece.id("textures/fx/gear5/glow.png");
	private static final int FULL = GuraMesh.FULL_BRIGHT;

	// ================================================================== vapeur (rubans voxel à inertie)

	private static final class Chain {
		final float ox, oy, oz, seg;
		final int n;
		final double[] x, y, z, px, py, pz;
		final float phase;
		boolean placed;

		Chain(float ox, float oy, float oz, int n, float seg, float phase) {
			this.ox = ox;
			this.oy = oy;
			this.oz = oz;
			this.n = n;
			this.seg = seg;
			this.phase = phase;
			x = new double[n];
			y = new double[n];
			z = new double[n];
			px = new double[n];
			py = new double[n];
			pz = new double[n];
		}
	}

	private static final class Rig {
		final List<Chain> chains = new ArrayList<>();
		long seen;
		float energy, energyO;
	}

	private static final Int2ObjectOpenHashMap<Rig> RIGS = new Int2ObjectOpenHashMap<>();

	/** Points d'attache (repère du corps : droite, haut, avant ; blocs pour un joueur de taille 1). */
	private static final float[][] ANCHORS = {
			{0.0F, 1.98F, -0.05F}, {0.22F, 1.55F, -0.12F}, {-0.22F, 1.55F, -0.12F}, {0.0F, 1.35F, -0.2F},
			{0.15F, 1.9F, 0.05F}, {-0.15F, 1.9F, 0.05F}, {0.38F, 0.8F, 0.0F}, {-0.38F, 0.8F, 0.0F}};

	private static Rig rig(Player p) {
		Rig r = RIGS.get(p.getId());
		if (r == null) {
			r = new Rig();
			int count = switch (Gear5Config.get().graphicsLevel) {
				case 0 -> 3;
				case 1 -> 5;
				default -> 8;
			};
			for (int i = 0; i < count; i++) {
				float[] a = ANCHORS[i];
				r.chains.add(new Chain(a[0], a[1], a[2], i < 3 ? 12 : 8, i < 3 ? 0.14F : 0.11F, i * 1.7F));
			}
			RIGS.put(p.getId(), r);
		}
		return r;
	}

	private static Vec3 bodyPoint(Player p, float right, float up, float fwd) {
		float s = p.getScale();
		float yaw = p.yBodyRot * Mth.DEG_TO_RAD;
		double fx = -Mth.sin(yaw), fz = Mth.cos(yaw);
		double rx = -fz, rz = fx;
		Gear5State st = Gear5Stage.stateOf(p);
		float lift = Gear5Body.lift(st, (float) (p.level().getGameTime() - st.phaseStart()));
		return new Vec3(p.getX() + (rx * right + fx * fwd) * s, p.getY() + up * s + lift, p.getZ() + (rz * right + fz * fwd) * s);
	}

	private static void tickRig(Player p, Gear5State s, long now) {
		Rig r = rig(p);
		r.seen = now;
		r.energyO = r.energy;
		float e = Gear5Body.energy(s, now);
		if (s.phase() == Gear5Timeline.AWAKENING) {
			e = Math.max(e, (now - s.phaseStart()) >= Gear5Timeline.DRUMS_END ? 0.6F : 0.0F);
		}
		r.energy = e;
		double vx = p.getX() - p.xo, vy = p.getY() - p.yo, vz = p.getZ() - p.zo;
		float t = now * 0.15F;
		for (Chain c : r.chains) {
			Vec3 a = bodyPoint(p, c.ox, c.oy, c.oz);
			if (!c.placed) {
				for (int i = 0; i < c.n; i++) {
					c.x[i] = c.px[i] = a.x;
					c.y[i] = c.py[i] = a.y + i * c.seg;
					c.z[i] = c.pz[i] = a.z;
				}
				c.placed = true;
			}
			c.px[0] = c.x[0];
			c.py[0] = c.y[0];
			c.pz[0] = c.z[0];
			c.x[0] = a.x;
			c.y[0] = a.y;
			c.z[0] = a.z;
			for (int i = 1; i < c.n; i++) {
				double nx = c.x[i] + (c.x[i] - c.px[i]) * 0.84;
				double ny = c.y[i] + (c.y[i] - c.py[i]) * 0.84;
				double nz = c.z[i] + (c.z[i] - c.pz[i]) * 0.84;
				// la vapeur monte, ondule, et traîne derrière le corps qui bouge (inertie)
				float k = (float) i / c.n;
				ny += 0.018 + 0.006 * k;
				nx += Mth.sin(t + c.phase + i * 0.6F) * 0.012 * k - vx * 0.05;
				nz += Mth.cos(t * 0.8F + c.phase + i * 0.5F) * 0.012 * k - vz * 0.05;
				ny -= vy * 0.03;
				c.px[i] = c.x[i];
				c.py[i] = c.y[i];
				c.pz[i] = c.z[i];
				c.x[i] = nx;
				c.y[i] = ny;
				c.z[i] = nz;
			}
			// contraintes de longueur (deux passes)
			for (int pass = 0; pass < 2; pass++) {
				for (int i = 1; i < c.n; i++) {
					double dx = c.x[i] - c.x[i - 1], dy = c.y[i] - c.y[i - 1], dz = c.z[i] - c.z[i - 1];
					double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
					double want = c.seg * p.getScale();
					if (d < 1.0E-6) {
						continue;
					}
					double f = (d - want) / d;
					c.x[i] -= dx * f;
					c.y[i] -= dy * f;
					c.z[i] -= dz * f;
				}
			}
		}
		// étincelles et petits nuages
		RandomSource rnd = p.getRandom();
		if (e > 0.2F && rnd.nextFloat() < 0.25F * e * (1 + Gear5Config.get().graphicsLevel)) {
			Vec3 at = bodyPoint(p, (rnd.nextFloat() - 0.5F) * 0.7F, 0.2F + rnd.nextFloat() * 1.8F, (rnd.nextFloat() - 0.5F) * 0.4F);
			SPARKS.add(new Spark(at, new Vec3((rnd.nextFloat() - 0.5F) * 0.04, 0.03 + rnd.nextFloat() * 0.04, (rnd.nextFloat() - 0.5F) * 0.04),
					8 + rnd.nextInt(10), 0.06F + rnd.nextFloat() * 0.06F, rnd.nextBoolean() ? 0xFFFFFF : Gear5Stage.WARM));
		}
	}

	// ================================================================== bouffées, étincelles, anneaux

	private static final class Puff {
		double x, y, z, px, py, pz, vx, vy, vz;
		final float s0, s1, alpha;
		final int life, color;
		final Quaternionf rot;
		int age;

		Puff(Vec3 p, Vec3 v, float s0, float s1, int life, float alpha, int color, RandomSource r) {
			x = px = p.x;
			y = py = p.y;
			z = pz = p.z;
			vx = v.x;
			vy = v.y;
			vz = v.z;
			this.s0 = s0;
			this.s1 = s1;
			this.life = life;
			this.alpha = alpha;
			this.color = color;
			this.rot = new Quaternionf().rotationXYZ(r.nextFloat() * 6.28F, r.nextFloat() * 6.28F, r.nextFloat() * 6.28F);
		}
	}

	private record Spark(Vec3 p, Vec3 v, int life, float size, int color, int[] age, double[] pos) {
		Spark(Vec3 p, Vec3 v, int life, float size, int color) {
			this(p, v, life, size, color, new int[1], new double[] {p.x, p.y, p.z, p.x, p.y, p.z});
		}
	}

	private static final class Ring {
		final Vec3 c, axis;
		final float r0, r1, width;
		final int life, color;
		final double delay;
		int age;

		Ring(Vec3 c, Vec3 axis, float r0, float r1, float width, int life, int color, double delay) {
			this.c = c;
			this.axis = axis;
			this.r0 = r0;
			this.r1 = r1;
			this.width = width;
			this.life = life;
			this.color = color;
			this.delay = delay;
		}
	}

	private static final List<Puff> PUFFS = new ArrayList<>();
	private static final List<Spark> SPARKS = new ArrayList<>();
	private static final List<Ring> RINGS = new ArrayList<>();

	private static int maxPuffs() {
		return switch (Gear5Config.get().graphicsLevel) {
			case 0 -> 120;
			case 1 -> 260;
			default -> 480;
		};
	}

	static void puff(Vec3 p, Vec3 v, float s0, float s1, int life, float alpha, int color) {
		if (PUFFS.size() >= maxPuffs()) {
			PUFFS.remove(0);
		}
		PUFFS.add(new Puff(p, v, s0, s1, life, alpha, color, RandomSource.create()));
	}

	static void ring(Vec3 c, Vec3 axis, float r0, float r1, float width, int life, int color) {
		RINGS.add(new Ring(c, axis, r0, r1, width, life, color, 0));
	}

	/** Bouffée de vapeur en couronne autour du joueur (passage, super saut, sortie). */
	static void burst(Player p, Vec3 at, float strength) {
		RandomSource r = p.getRandom();
		int n = (int) (10 + 24 * strength) * (1 + Gear5Config.get().graphicsLevel) / 3;
		for (int i = 0; i < n; i++) {
			double a = r.nextDouble() * Math.PI * 2.0;
			double sp = 0.08 + 0.2 * strength * r.nextDouble();
			puff(at.add(Math.cos(a) * 0.4, 0.2 + r.nextDouble() * 1.4, Math.sin(a) * 0.4), new Vec3(Math.cos(a) * sp, 0.03 + r.nextDouble() * 0.06,
					Math.sin(a) * sp), 0.12F, 0.35F + 0.3F * strength, 18 + r.nextInt(14), 0.8F, i % 3 == 0 ? Gear5Stage.BLUE : 0xFFFFFF);
		}
		ring(at.add(0, 0.1, 0), new Vec3(0, 1, 0), 0.3F, 2.0F + 3.0F * strength, 0.5F, 12, 0xFFFFFF);
	}

	/** Éveil : anneaux blancs qui remontent des mains vers la tête, spirales de vapeur. */
	static void whiteWave(Player p, float progress) {
		RandomSource r = p.getRandom();
		float h = Mth.clamp(progress, 0.0F, 1.0F);
		Vec3 base = bodyPoint(p, 0.0F, 0.75F + 1.2F * h, 0.0F);
		if (p.level().getGameTime() % 3 == 0) {
			RINGS.add(new Ring(base, new Vec3(0, 1, 0), 0.25F, 0.7F, 0.12F, 8, 0xFFFFFF, 0));
		}
		float a = p.level().getGameTime() * 0.5F;
		for (int k = 0; k < 2; k++) {
			float ang = a + k * Mth.PI;
			Vec3 at = bodyPoint(p, Mth.cos(ang) * 0.7F, 0.1F + h * 1.9F, Mth.sin(ang) * 0.7F);
			puff(at, new Vec3(0, 0.05 + r.nextDouble() * 0.03, 0), 0.08F, 0.22F, 20, 0.7F, 0xFFFFFF);
		}
	}

	// ================================================================== techniques

	private static final class Target {
		Vec3 at;
		float size, charge;
		int ability;
		long since;
	}

	private static final Int2ObjectOpenHashMap<Target> TARGETS = new Int2ObjectOpenHashMap<>();

	static void target(Player p, Gear5EventPayload e) {
		Target t = new Target();
		t.at = new Vec3(e.x(), e.y(), e.z());
		t.size = e.a();
		t.charge = e.b();
		t.ability = (int) e.c();
		t.since = e.start();
		TARGETS.put(p.getId(), t);
		if (t.ability == Gear5Timeline.AB_BAJRANG) {
			Gear5Stage.sound(p, Gear5Sounds.WHOOSH, 1.5F, 0.5F);
		}
	}

	private static final class Sheet {
		Vec3 anchor;
		float yaw;
		long start, releaseAt = -1;
		float wobble, wobbleV;
		Object[] material;
		ElasticTerrain.Wave hollow;
	}

	private static final Int2ObjectOpenHashMap<Sheet> SHEETS = new Int2ObjectOpenHashMap<>();

	static void shield(Player p, Gear5EventPayload e) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		if (e.a() > 0.5F) {
			Sheet s = new Sheet();
			s.anchor = new Vec3(e.x(), e.y(), e.z());
			s.yaw = e.c();
			s.start = level.getGameTime();
			s.material = ElasticTerrain.topMaterial(level, Mth.floor(e.x()), Mth.floor(e.y()), Mth.floor(e.z()));
			Gear5Config c = Gear5Config.get();
			// le sol devant le joueur est arraché vers le haut : un creux reste à sa place
			s.hollow = ElasticTerrain.hold(e.x(), e.y(), e.z(), (float) c.shieldWidth * 0.55F, 0.6F, 0.25F);
			SHEETS.put(p.getId(), s);
		} else {
			Sheet s = SHEETS.get(p.getId());
			if (s != null && s.releaseAt < 0) {
				s.releaseAt = level.getGameTime();
				if (s.hollow != null) {
					s.hollow.release(ElasticTerrain.now(0.0F));
				}
			}
		}
	}

	static void shieldCatch(Player p, Gear5EventPayload e) {
		Sheet s = SHEETS.get(p.getId());
		if (s != null) {
			s.wobbleV += e.a() > 1.5F ? 0.9F : 0.5F;
		}
		Vec3 at = new Vec3(e.x(), e.y(), e.z());
		RINGS.add(new Ring(at, s == null ? new Vec3(0, 0, 1) : Vec3.directionFromRotation(0, s.yaw), 0.1F, 1.4F, 0.3F, 8, 0xFFFFFF, 0));
		Gear5Stage.sound(p, Gear5Sounds.RUBBER_HIT, 1.0F, e.a() > 1.5F ? 0.7F : 1.3F);
	}

	static void combo(Player p, int index, Vec3 at) {
		float r = index == 3 ? 1.6F : 0.8F;
		Vec3 axis = at.subtract(p.getEyePosition());
		axis = axis.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : axis.normalize();
		RINGS.add(new Ring(at, axis, 0.1F, r, 0.25F, 6, 0xFFFFFF, 0));
		if (index == 3) {
			RINGS.add(new Ring(at, axis, 0.2F, r * 2.0F, 0.2F, 10, Gear5Stage.BLUE, 0));
		}
		SPARKS.add(new Spark(at, Vec3.ZERO, 4, 0.5F + 0.3F * index, 0xFFFFFF));
		if (p == Minecraft.getInstance().player) {
			Gear5Camera.kick(0.6F + 0.4F * index);
			Gear5FirstPerson.punch(index);
		}
	}

	static void impact(Player owner, Gear5EventPayload e) {
		Minecraft mc = Minecraft.getInstance();
		Vec3 at = new Vec3(e.x(), e.y(), e.z());
		float radius = e.a(), strength = e.b();
		int kind = (int) e.c();
		boolean near = mc.player != null && mc.player.distanceToSqr(at) < (radius + 24.0) * (radius + 24.0);
		boolean mine = owner == mc.player;
		switch (kind) {
			case Gear5EventPayload.IMPACT_LIBERATION -> {
				ElasticTerrain.bowl(at.x, at.y, at.z, Math.min(15.0F, radius), 1.2F, 0.0);
				ElasticTerrain.ring(at.x, at.y, at.z, radius * 1.4F, 0.5F, 16.0F, 10.0F, 2.0F, 3.0);
				for (int k = 0; k < 3; k++) {
					RINGS.add(new Ring(at.add(0, 0.2 + k * 0.6, 0), new Vec3(0, 1, 0), 0.5F, radius, 0.8F - k * 0.2F, 16 + k * 4, k == 1 ? Gear5Stage.BLUE : 0xFFFFFF, k * 2));
				}
				burst(owner, at, 1.5F);
				Gear5Stage.sound(owner, Gear5Sounds.DECOMPRESS, 2.0F, 0.8F);
				Gear5Stage.sound(owner, Gear5Sounds.THUNDER, 1.5F, 1.2F);
				Gear5Stage.whiteBolts(owner, 6, 6.0F, e.seed());
				if (mine) {
					Gear5Hud.flash(1.0F, 0xFFFFFF);
					Gear5Camera.shake(3.0F, 16);
				} else if (near) {
					Gear5Camera.shake(1.2F, 10);
				}
			}
			case Gear5EventPayload.IMPACT_TRANSITION -> {
				ElasticTerrain.bowl(at.x, at.y, at.z, radius, 0.45F, 0.0);
				RINGS.add(new Ring(at.add(0, 0.2, 0), new Vec3(0, 1, 0), 0.4F, radius, 0.6F, 12, 0xFFFFFF, 0));
				if (mine) {
					Gear5Hud.flash(0.6F, 0xFFFFFF);
				}
			}
			case Gear5EventPayload.IMPACT_GIGANT_STEP -> {
				ElasticTerrain.bowl(at.x, at.y, at.z, radius, 0.7F, 0.0);
				Gear5Steps.dust(owner, at.x, at.y, at.z, radius * 0.6F, 16);
				if (near) {
					Gear5Camera.shake(mine ? 1.2F : 0.8F, 8);
				}
			}
			case Gear5EventPayload.IMPACT_KAMINARI -> {
				ElasticTerrain.bowl(at.x, at.y, at.z, radius * 1.4F, 0.6F + 0.6F * strength, 0.0);
				RandomSource r = RandomSource.create(e.seed());
				for (int k = 0; k < 4 + (int) (strength * 4); k++) {
					double a = r.nextDouble() * Math.PI * 2.0;
					Vec3 top = at.add(Math.cos(a) * radius * 0.4, 24.0 + r.nextDouble() * 6, Math.sin(a) * radius * 0.4);
					HakiLightningRenderer.spawn(HakiLightningRenderer.Anchor.fixed(top), at.subtract(top), 0.5F + 0.4F * strength, 8.0F, 1.5F, 4,
							1.0F, r.nextLong(), 0x6F86B8, Gear5Stage.BLUE, 0xFFFFFF, 0xFFFFFF);
				}
				RINGS.add(new Ring(at.add(0, 0.2, 0), new Vec3(0, 1, 0), 0.3F, radius * 2.0F, 0.6F, 12, Gear5Stage.BLUE, 0));
				if (near) {
					Gear5Hud.flash(mine ? 0.7F : 0.4F, Gear5Stage.BLUE);
					Gear5Camera.shake(mine ? 2.0F : 1.0F, 12);
				}
				if (mine) {
					Gear5Camera.recoil(3.0F, 1.5F);
				}
			}
			case Gear5EventPayload.IMPACT_GATLING -> {
				ElasticTerrain.bowl(at.x, at.y - 1.0, at.z, radius, 0.4F, 0.0);
				RINGS.add(new Ring(at, Vec3.directionFromRotation(0, owner.getYRot()), 0.2F, radius, 0.5F, 10, 0xFFFFFF, 0));
				if (mine) {
					Gear5Camera.recoil(2.5F, 1.2F);
				}
			}
			case Gear5EventPayload.IMPACT_COMBO -> {
				ElasticTerrain.bowl(at.x, at.y, at.z, radius, 0.35F, 0.0);
				ElasticTerrain.ring(at.x, at.y, at.z, radius * 1.8F, 0.25F, 10.0F, 14.0F, 3.0F, 1.0);
				RINGS.add(new Ring(at.add(0, 0.15, 0), new Vec3(0, 1, 0), 0.2F, radius, 0.4F, 10, 0xFFFFFF, 0));
			}
			case Gear5EventPayload.IMPACT_BAJRANG -> {
				float r = Math.min(25.0F, radius);
				ElasticTerrain.bowl(at.x, at.y, at.z, r, Math.min(2.4F, 0.8F + r * 0.06F), 0.0);
				ElasticTerrain.ring(at.x, at.y, at.z, Math.min(25.0F, r * 1.3F), 0.9F, 18.0F, 8.0F, 1.6F, 4.0);
				for (int k = 0; k < 3; k++) {
					RINGS.add(new Ring(at.add(0, 0.3 + k, 0), new Vec3(0, 1, 0), 1.0F, r * (1.0F + 0.3F * k), 1.2F, 18 + k * 5, k == 0 ? 0xFFFFFF : Gear5Stage.BLUE, k * 3));
				}
				Gear5Steps.dust(owner, at.x, at.y, at.z, r * 0.6F, 60);
				for (int k = 0; k < 30; k++) {
					double a = k / 30.0 * Math.PI * 2.0;
					puff(at.add(Math.cos(a) * r * 0.5, 0.5, Math.sin(a) * r * 0.5), new Vec3(Math.cos(a) * 0.4, 0.15, Math.sin(a) * 0.4), 0.6F, 2.2F, 30,
							0.7F, 0xFFFFFF);
				}
				if (near) {
					Gear5Hud.flash(mine ? 0.9F : 0.5F, 0xFFFFFF);
					Gear5Camera.shake(mine ? 4.0F : 2.0F, 20);
				}
				if (mine) {
					Gear5Camera.recoil(6.0F, 2.0F);
				}
			}
			default -> {
			}
		}
	}

	/** Animation de test d'une technique : cible fictive devant le joueur. */
	static void testAbility(Player p, Gear5State s, int anim) {
		Target t = new Target();
		t.at = p.position().add(p.getLookAngle().multiply(1, 0, 1).normalize().scale(14.0));
		t.ability = s.ability();
		t.size = anim == 11 ? 15.0F : 4.5F;
		t.charge = 1.0F;
		t.since = p.level().getGameTime();
		TARGETS.put(p.getId(), t);
	}

	private static void tickAbility(Player p, Gear5State s, long now) {
		long t = now - s.abilityStart();
		int held = s.abilityData();
		RandomSource r = p.getRandom();
		switch (s.ability()) {
			case Gear5Timeline.AB_GIGANT -> {
				// gonflement : vapeur dense pendant la croissance ; dégonflement à la fin
				if (t < 40 && r.nextFloat() < 0.8F) {
					puff(bodyPoint(p, (r.nextFloat() - 0.5F) * 0.8F, r.nextFloat() * 1.8F, (r.nextFloat() - 0.5F) * 0.5F),
							new Vec3((r.nextFloat() - 0.5F) * 0.2, 0.08, (r.nextFloat() - 0.5F) * 0.2), 0.3F * p.getScale() * 0.3F + 0.2F,
							0.8F * p.getScale() * 0.3F + 0.5F, 24, 0.7F, 0xFFFFFF);
				}
			}
			case Gear5Timeline.AB_KAMINARI -> {
				Vec3 hand = bodyPoint(p, 0.35F, 2.35F, 0.05F);
				if (t == 1) {
					// l'éclair est attrapé dans le ciel
					Vec3 top = hand.add(0, 28, 0);
					HakiLightningRenderer.spawn(HakiLightningRenderer.Anchor.fixed(top), hand.subtract(top), 0.45F, 9.0F, 3.0F, 4, 1.0F,
							s.seed(), 0x6F86B8, Gear5Stage.BLUE, 0xFFFFFF, 0xFFFFFF);
					Gear5Stage.sound(p, Gear5Sounds.THUNDER, 1.2F, 1.3F);
				}
				if (t >= Gear5Timeline.KAMINARI_CATCH && (held == 0 || t < held - 1 + Gear5Timeline.KAMINARI_THROW) && t % 3 == 0) {
					// tenu comme une corde lumineuse au bout du bras
					Player pp = p;
					HakiLightningRenderer.spawn(f -> bodyPoint(pp, 0.35F, 2.35F, 0.05F), new Vec3((r.nextDouble() - 0.5) * 2.5, 1.5 + r.nextDouble(),
							(r.nextDouble() - 0.5) * 2.5), 0.12F, 4.0F, 0.5F, 2, 0.8F, r.nextLong(), 0x6F86B8, Gear5Stage.BLUE, 0xFFFFFF, 0xFFFFFF);
				}
				Target tg = TARGETS.get(p.getId());
				if (held > 0 && tg != null && t == held - 1 + Gear5Timeline.KAMINARI_THROW) {
					HakiLightningRenderer.spawn(HakiLightningRenderer.Anchor.fixed(hand), tg.at.subtract(hand), 0.35F + 0.25F * tg.charge,
							Gear5Timeline.KAMINARI_TRAVEL + 6.0F, Gear5Timeline.KAMINARI_TRAVEL, 5, 1.0F, s.seed() + 7, 0x6F86B8, Gear5Stage.BLUE,
							0xFFFFFF, 0xFFFFFF);
					Gear5Stage.sound(p, Gear5Sounds.KAMINARI, 1.4F, 1.0F);
				}
			}
			case Gear5Timeline.AB_GATLING -> {
				if (t % 4 == 0 && (held == 0 || t < held - 1 + Gear5Timeline.GATLING_FINISH)) {
					Gear5Stage.sound(p, Gear5Sounds.GATLING, 0.6F, 0.9F + r.nextFloat() * 0.3F);
				}
			}
			case Gear5Timeline.AB_BAJRANG -> {
				if (held == 0) {
					// charge : le bras géant gonfle derrière le joueur, la vapeur tourbillonne
					if (t % 10 == 0) {
						Gear5Stage.sound(p, Gear5Sounds.BAJRANG_CHARGE, 0.8F, 0.7F + t / 240.0F);
					}
					float d = (float) Gear5Timeline.bajrangDiameter(Gear5Config.get().bajrangDiameters, (int) t);
					if (r.nextFloat() < 0.7F) {
						Vec3 back = bodyPoint(p, 0.4F, 1.5F, -0.4F - d * 0.4F);
						puff(back.add((r.nextDouble() - 0.5) * d, (r.nextDouble() - 0.5) * d, (r.nextDouble() - 0.5) * d), new Vec3(0, 0.05, 0),
								0.2F + d * 0.05F, 0.5F + d * 0.1F, 20, 0.5F, 0xFFFFFF);
					}
				}
			}
			default -> {
			}
		}
	}

	// ================================================================== tick

	static void tickPlayer(Player p, Gear5State s, long now) {
		boolean visible = s.phase() == Gear5Timeline.ACTIVE || s.phase() == Gear5Timeline.TRANSITION || s.phase() == Gear5Timeline.EXITING
				|| s.phase() == Gear5Timeline.AWAKENING;
		if (visible) {
			tickRig(p, s, now);
		}
		if (s.ability() != Gear5Timeline.AB_NONE) {
			tickAbility(p, s, now);
		}
		if (s.phase() == Gear5Timeline.EXITING && now % 2 == 0) {
			// la vapeur s'échappe et retombe
			RandomSource r = p.getRandom();
			puff(bodyPoint(p, (r.nextFloat() - 0.5F) * 0.6F, 1.0F + r.nextFloat(), 0.0F), new Vec3((r.nextFloat() - 0.5F) * 0.1, 0.02, (r.nextFloat() - 0.5F) * 0.1),
					0.15F, 0.4F, 24, 0.6F, 0xFFFFFF);
		}
	}

	static void tick(Minecraft mc, long now) {
		for (Puff p : PUFFS) {
			p.px = p.x;
			p.py = p.y;
			p.pz = p.z;
			p.x += p.vx;
			p.y += p.vy;
			p.z += p.vz;
			p.vx *= 0.9;
			p.vy = p.vy * 0.92 + 0.004;
			p.vz *= 0.9;
			p.age++;
		}
		PUFFS.removeIf(p -> p.age >= p.life);
		for (Spark s : SPARKS) {
			double[] q = s.pos();
			q[3] = q[0];
			q[4] = q[1];
			q[5] = q[2];
			q[0] += s.v().x;
			q[1] += s.v().y;
			q[2] += s.v().z;
			s.age()[0]++;
		}
		SPARKS.removeIf(s -> s.age()[0] >= s.life());
		for (Ring r : RINGS) {
			r.age++;
		}
		RINGS.removeIf(r -> r.age >= r.life + r.delay);
		RIGS.int2ObjectEntrySet().removeIf(e -> now - e.getValue().seen > 20);
		SHEETS.int2ObjectEntrySet().removeIf(e -> {
			Sheet s = e.getValue();
			s.wobbleV += -s.wobble * 0.25F;
			s.wobbleV *= 0.82F;
			s.wobble += s.wobbleV;
			long maxLife = (long) (Gear5Config.get().shieldSeconds * 20.0) + 40;
			return (s.releaseAt >= 0 && now - s.releaseAt > 14) || now - s.start > maxLife;
		});
		TARGETS.int2ObjectEntrySet().removeIf(e -> now - e.getValue().since > 400);
	}

	static void clear() {
		RIGS.clear();
		PUFFS.clear();
		SPARKS.clear();
		RINGS.clear();
		TARGETS.clear();
		SHEETS.clear();
	}

	// ================================================================== rendu

	private static ModelPart armWide, armSlim;

	private static ModelPart arm(boolean slim) {
		if (slim ? armSlim == null : armWide == null) {
			ModelPart root = LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, slim), 64, 64).bakeRoot();
			ModelPart a = root.getChild("right_arm");
			a.resetPose();
			a.x = a.y = a.z = 0.0F;
			if (slim) {
				armSlim = a;
			} else {
				armWide = a;
			}
		}
		return slim ? armSlim : armWide;
	}

	static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		Vec3 cam = ctx.levelState().cameraRenderState.pos;
		float partial = ctx.levelState().worldPartialTicks;
		long now = mc.level.getGameTime();
		renderSteam(ctx, cam, partial);
		renderGlow(ctx, cam, partial);
		renderRings(ctx, cam, partial);
		for (Player p : mc.level.players()) {
			Gear5State s = Gear5Stage.stateOf(p);
			if (s.ability() == Gear5Timeline.AB_GATLING || s.ability() == Gear5Timeline.AB_BAJRANG) {
				renderArms(ctx, cam, partial, p, s, now);
			}
		}
		renderSheets(ctx, cam, partial, now);
	}

	private static void renderSteam(LevelRenderContext ctx, Vec3 cam, float partial) {
		if (RIGS.isEmpty() && PUFFS.isEmpty()) {
			return;
		}
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityTranslucentEmissive(STEAM), (pose, vc) -> {
			Quaternionf rot = new Quaternionf();
			for (Rig r : RIGS.values()) {
				float e = Mth.lerp(partial, r.energyO, r.energy);
				if (e <= 0.02F) {
					continue;
				}
				for (Chain c : r.chains) {
					for (int i = 1; i < c.n; i++) {
						float k = (float) i / c.n;
						float x = (float) (Mth.lerp(partial, c.px[i], c.x[i]) - cam.x);
						float y = (float) (Mth.lerp(partial, c.py[i], c.y[i]) - cam.y);
						float z = (float) (Mth.lerp(partial, c.pz[i], c.z[i]) - cam.z);
						float half = (0.075F - 0.045F * k) * (0.6F + 0.4F * e);
						int color = GuraMesh.argb(e * (0.9F - 0.65F * k), k < 0.5F ? 0xFFFFFF : Gear5Stage.BLUE);
						rot.rotationXYZ(i * 0.7F + c.phase, i * 0.4F, 0.0F);
						GuraMesh.cube(vc, pose, new Vector3f(x, y, z), half, rot, color, FULL);
					}
				}
			}
			for (Puff p : PUFFS) {
				float k = (p.age + partial) / p.life;
				float a = p.alpha * Math.min(1.0F, k / 0.1F) * (1.0F - k);
				if (a <= 0.01F) {
					continue;
				}
				float half = Mth.lerp(k, p.s0, p.s1) * 0.5F;
				Vector3f c = new Vector3f((float) (Mth.lerp(partial, p.px, p.x) - cam.x), (float) (Mth.lerp(partial, p.py, p.y) - cam.y),
						(float) (Mth.lerp(partial, p.pz, p.z) - cam.z));
				GuraMesh.cube(vc, pose, c, half, p.rot, GuraMesh.argb(a, p.color), FULL);
			}
		});
	}

	private static void renderGlow(LevelRenderContext ctx, Vec3 cam, float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (RIGS.isEmpty() && SPARKS.isEmpty()) {
			return;
		}
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.eyes(GLOW), (pose, vc) -> {
			// lueur douce autour du corps, qui bat avec les tambours (toutes les 2 s)
			for (Player p : mc.level.players()) {
				Rig r = RIGS.get(p.getId());
				if (r == null) {
					continue;
				}
				float e = Mth.lerp(partial, r.energyO, r.energy);
				if (e <= 0.02F || (p == mc.player && mc.options.getCameraType().isFirstPerson())) {
					continue;
				}
				float t = (mc.level.getGameTime() + partial) % 40.0F;
				float beat = (float) Math.exp(-t / 4.0F);
				Vec3 c = p.getPosition(partial).add(0, 1.0 * p.getScale(), 0).subtract(cam);
				billboard(vc, new Vector3f((float) c.x, (float) c.y, (float) c.z), 1.3F * p.getScale() * (1.0F + 0.12F * beat),
						GuraMesh.argb(e * (0.14F + 0.12F * beat), Gear5Stage.BLUE));
			}
			for (Spark s : SPARKS) {
				float k = (s.age()[0] + partial) / s.life();
				double[] q = s.pos();
				Vector3f c = new Vector3f((float) (Mth.lerp(partial, q[3], q[0]) - cam.x), (float) (Mth.lerp(partial, q[4], q[1]) - cam.y),
						(float) (Mth.lerp(partial, q[5], q[2]) - cam.z));
				billboard(vc, c, s.size() * (1.0F - 0.5F * k), GuraMesh.argb(1.0F - k, s.color()));
			}
		});
	}

	private static void renderRings(LevelRenderContext ctx, Vec3 cam, float partial) {
		if (RINGS.isEmpty()) {
			return;
		}
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityTranslucentEmissive(GuraMesh.RING), (pose, vc) -> {
			for (Ring r : RINGS) {
				float age = (float) (r.age + partial - r.delay);
				if (age < 0.0F) {
					continue;
				}
				float k = Mth.clamp(age / r.life, 0.0F, 1.0F);
				float ease = 1.0F - (1.0F - k) * (1.0F - k);
				float rad = Mth.lerp(ease, r.r0, r.r1);
				float a = (1.0F - k) * 0.85F;
				Vector3f c = new Vector3f((float) (r.c.x - cam.x), (float) (r.c.y - cam.y), (float) (r.c.z - cam.z));
				GuraMesh.ring(vc, pose, c, new Vector3f((float) r.axis.x, (float) r.axis.y, (float) r.axis.z), Math.max(0.0F, rad - r.width), rad,
						GuraMesh.argb(a, r.color), 40, 0.0F, 0.02F, age);
			}
		});
	}

	private static void billboard(VertexConsumer vc, Vector3f c, float size, int color) {
		Vector3f f = new Vector3f(c).negate();
		if (f.lengthSquared() < 0.04F) {
			return;
		}
		f.normalize();
		Vector3f right = new Vector3f(0, 1, 0).cross(f);
		if (right.lengthSquared() < 1.0E-6F) {
			right.set(1, 0, 0);
		}
		right.normalize().mul(size);
		Vector3f up = new Vector3f(f).cross(right).normalize().mul(size);
		float[][] k = {{-1, -1, 0, 1}, {1, -1, 1, 1}, {1, 1, 1, 0}, {-1, 1, 0, 0}};
		for (float[] q : k) {
			vc.addVertex(c.x + right.x * q[0] + up.x * q[1], c.y + right.y * q[0] + up.y * q[1], c.z + right.z * q[0] + up.z * q[1]).setColor(color)
					.setUv(q[2], q[3]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL).setNormal(0.0F, 0.0F, 1.0F);
		}
	}

	/** Poings de la Dawn Gatling (8 à 16) et bras géant du Bajrang Gun : de vrais bras, avec la peau du joueur. */
	private static void renderArms(LevelRenderContext ctx, Vec3 cam, float partial, Player p, Gear5State s, long now) {
		if (!(p instanceof AbstractClientPlayer cp)) {
			return;
		}
		boolean slim = cp.getSkin().model() == PlayerModelType.SLIM;
		Identifier skin = cp.getSkin().body().texturePath();
		ModelPart arm = arm(slim);
		RenderType rt = RenderTypes.entityTranslucent(skin);
		float t = (float) (now - s.abilityStart()) + partial;
		int held = s.abilityData();
		Vec3 base = p.getPosition(partial);
		float yaw = Mth.rotLerp(partial, p.yHeadRotO, p.getYHeadRot());
		float pitch = Mth.lerp(partial, p.xRotO, p.getXRot());
		Vec3 look = Vec3.directionFromRotation(pitch, yaw);
		Vec3 right = new Vec3(-look.z, 0, look.x).normalize();
		float sc = p.getScale();
		Vec3 shoulder = base.add(0, 1.4 * sc, 0);
		Minecraft mc = Minecraft.getInstance();
		// 1re personne : les bras du monde partent devant et sous la caméra (sinon leur base traverse l'écran) ; les bras
		// du joueur sont dessinés par Gear5FirstPerson
		boolean firstPerson = p == mc.player && mc.options.getCameraType().isFirstPerson();
		if (firstPerson) {
			shoulder = p.getEyePosition(partial).add(look.scale(0.9)).add(0, -0.5, 0);
		}
		int light = LightCoordsUtil.getLightCoords(p.level(), p.blockPosition().above());
		PoseStack ps = ctx.poseStack();
		if (s.ability() == Gear5Timeline.AB_GATLING) {
			boolean firing = held == 0 || t < held - 1 + Gear5Timeline.GATLING_FINISH;
			if (!firing || t < Gear5Timeline.GATLING_WINDUP) {
				return;
			}
			int count = switch (Gear5Config.get().graphicsLevel) {
				case 0 -> 8;
				case 1 -> 12;
				default -> 16;
			};
			float range = (float) Gear5Config.get().gatlingRange * 0.55F;
			for (int i = 0; i < count; i++) {
				// chaque poing part et revient très vite, à un angle différent du cône
				float ph = (t * 0.9F + i * 0.37F) % 1.0F;
				float ext = ph < 0.5F ? ph * 2.0F : 2.0F - ph * 2.0F;
				ext = ext * ext * (3.0F - 2.0F * ext);
				float ang = i * 2.399F;
				float spread = 0.55F * (0.3F + 0.7F * ((i * 0.618F) % 1.0F));
				Vec3 dir = look.add(right.scale(Mth.cos(ang) * spread)).add(0, Mth.sin(ang) * spread * 0.7, 0).normalize();
				Vec3 from = shoulder.add(right.scale((i % 2 == 0 ? 0.35 : -0.35) * sc));
				float len = (0.6F + range * ext) * sc;
				if (firstPerson && ext < 0.2F) {
					continue;   // un poing qui revient tout près de la caméra : rien à voir
				}
				drawArm(ctx, ps, cam, arm, rt, from, dir, len, (firstPerson ? 0.6F : 1.1F) * sc, light,
						GuraMesh.argb(0.25F + 0.75F * ext, 0xFFFFFF));
			}
			return;
		}
		// Bajrang Gun
		Target tg = TARGETS.get(p.getId());
		if (held == 0) {
			if (firstPerson) {
				return;   // le bras qui gonfle est derrière la caméra (Gear5FirstPerson montre le bras tiré en arrière)
			}
			float d = (float) Gear5Timeline.bajrangDiameter(Gear5Config.get().bajrangDiameters, (int) t);
			float grow = Math.min(1.0F, t / 10.0F);
			// le bras gonfle derrière le joueur, tendu vers le ciel
			Vec3 from = shoulder.add(right.scale(0.45 * sc));
			Vec3 dir = look.scale(-0.6).add(0, 0.8, 0).normalize();
			drawArm(ctx, ps, cam, arm, rt, from, dir, (1.0F + d * 0.6F) * grow, Math.max(1.0F, d / 0.25F * 0.4F) * grow, 0xF000F0,
					GuraMesh.argb(1.0F, 0xFFFFFF));
			return;
		}
		if (tg == null) {
			return;
		}
		float r = t - (held - 1);
		float fall = Gear5Timeline.BAJRANG_FALL, back = Gear5Timeline.BAJRANG_RETRACT;
		float ext = r < fall ? Gear5Body.smooth(r / fall) : r < fall + 4 ? 1.0F : 1.0F - Gear5Body.smooth((r - fall - 4) / back);
		if (ext <= 0.01F) {
			return;
		}
		Vec3 from = firstPerson ? shoulder.add(look.scale(1.6)).add(right.scale(0.8)) : shoulder.add(right.scale(0.45 * sc));
		Vec3 to = tg.at.add(0, tg.size * 0.5, 0);
		Vec3 d = to.subtract(from);
		double len = d.length();
		if (len < 0.5) {
			return;
		}
		float width = tg.size / 0.25F * 0.25F;   // diamètre visé (blocs) / largeur du bras (0,25 bloc), réduit : le poing grossit au bout
		drawArm(ctx, ps, cam, arm, rt, from, d.scale(1.0 / len), (float) (len * ext), Math.max(1.0F, width * 0.7F), 0xF000F0,
				GuraMesh.argb(1.0F, 0xFFFFFF));
	}

	/** Un bras (pièce du modèle du joueur) de from vers dir, long de len blocs, épaissi de widthScale. */
	private static void drawArm(LevelRenderContext ctx, PoseStack ps, Vec3 cam, ModelPart arm, RenderType rt, Vec3 from, Vec3 dir, float len,
			float widthScale, int light, int color) {
		ps.pushPose();
		ps.translate(from.x - cam.x, from.y - cam.y, from.z - cam.z);
		ps.rotate(new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F, (float) dir.x, (float) dir.y, (float) dir.z));
		// le bras va de -2 à 10 pixels sous l'épaule : 0,75 bloc ; on centre l'épaule à 0
		ps.scale(widthScale, len / 0.75F, widthScale);
		ps.translate(0.0F, 2.0F / 16.0F, 0.0F);
		ctx.submitNodeCollector().submitModelPart(arm, ps, rt, light, OverlayTexture.NO_OVERLAY, null, color);
		ps.popPose();
	}

	/** Tapis de terrain du bouclier : la vraie texture du sol, tirée vers le haut, qui ondule et rebondit. */
	private static void renderSheets(LevelRenderContext ctx, Vec3 cam, float partial, long now) {
		if (SHEETS.isEmpty()) {
			return;
		}
		Gear5Config c = Gear5Config.get();
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), GuraMesh.blockType(), (pose, vc) -> {
			for (Sheet s : SHEETS.values()) {
				float t = now - s.start + partial;
				float rise = Gear5Body.smooth(t / 6.0F);
				if (s.releaseAt >= 0) {
					float rt = now - s.releaseAt + partial;
					// relâché : il claque vers le sol en rebondissant
					rise *= Math.max(0.0F, 1.0F - rt / 8.0F) + 0.2F * (float) Math.exp(-rt / 3.0F) * Mth.sin(rt * 1.4F);
				}
				if (rise <= 0.01F) {
					continue;
				}
				float u0 = 0, u1 = 1, v0 = 0, v1 = 1;
				int tint = 0xFFFFFFFF, light = FULL;
				if (s.material != null && s.material[0] instanceof BakedQuad q) {
					u0 = v0 = 1;
					u1 = v1 = 0;
					for (int i = 0; i < 4; i++) {
						long uv = q.packedUV(i);
						u0 = Math.min(u0, UVPair.unpackU(uv));
						u1 = Math.max(u1, UVPair.unpackU(uv));
						v0 = Math.min(v0, UVPair.unpackV(uv));
						v1 = Math.max(v1, UVPair.unpackV(uv));
					}
					tint = (Integer) s.material[1];
					light = (Integer) s.material[3];
				}
				Vec3 fwd = Vec3.directionFromRotation(0, s.yaw);
				Vec3 rgt = new Vec3(-fwd.z, 0, fwd.x);
				float w = (float) c.shieldWidth, h = (float) c.shieldHeight * rise;
				int nx = 6, ny = 4;
				Vec3 base = s.anchor.subtract(cam);
				float wob = s.wobble;
				for (int i = 0; i < nx; i++) {
					for (int j = 0; j < ny; j++) {
						Vec3[] q = new Vec3[4];
						int[][] corners = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j + 1}};
						for (int k = 0; k < 4; k++) {
							float sx = corners[k][0] / (float) nx, sy = corners[k][1] / (float) ny;
							// bombé vers l'avant au centre, la base reste collée au sol ; vibration quand un projectile frappe
							float bulge = (float) (Math.sin(sx * Math.PI) * Math.sin(sy * Math.PI * 0.5)) * (0.35F + 0.6F * wob);
							float lean = sy * sy * 0.25F;
							q[k] = base.add(rgt.scale((sx - 0.5F) * w)).add(0, sy * h, 0).add(fwd.scale(bulge - lean));
						}
						Vec3 n = q[1].subtract(q[0]).cross(q[3].subtract(q[0])).normalize();
						for (int side = 0; side < 2; side++) {
							for (int k = 0; k < 4; k++) {
								int kk = side == 0 ? k : 3 - k;
								float cu = corners[kk][0] % 2 == 0 ? u0 : u1, cv = corners[kk][1] % 2 == 0 ? v1 : v0;
								Vec3 v = q[kk];
								float sn = side == 0 ? 1.0F : -1.0F;
								vc.addVertex(pose, (float) v.x, (float) v.y, (float) v.z).setColor(tint).setUv(cu, cv).setOverlay(OverlayTexture.NO_OVERLAY)
										.setLight(light).setNormal(pose, (float) n.x * sn, (float) n.y * sn, (float) n.z * sn);
							}
						}
					}
				}
			}
		});
	}

	static boolean visible(Player p) {
		return Gear5.transformed(p);
	}
}
