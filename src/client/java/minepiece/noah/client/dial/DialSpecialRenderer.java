package minepiece.noah.client.dial;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.function.Consumer;
import minepiece.noah.dial.DialData;
import minepiece.noah.dial.DialType;
import minepiece.noah.dial.Dials;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Rendu 3D d'un Dial tenu, posé au sol, dans un cadre (item JSON : « minecraft:special », type « minepiece:dial ») ; dans
 * l'inventaire c'est l'icône 2D (textures/item/&lt;id&gt;_dial.png). Le VRAI modèle Blender, avec sa lueur selon l'état :
 *  - vide : éteint ; en charge : lueur douce (selon le remplissage) ; chargé : lueur qui pulse ; relâche : pleine lueur ;
 *  - Impact et Reject chargés vibrent un peu (le Reject plus fort) : la coquille contient un choc.
 * La lueur suit l'alpha (26.3 : le rendu lumineux n'est plus additif) et ne dessine que le masque des rainures.
 */
public final class DialSpecialRenderer implements SpecialModelRenderer<DialSpecialRenderer.Arg> {
	/** Ce que le rendu retient d'un objet : intensité de la lueur (0..1) et tremblement (px). */
	public record Arg(float glow, float shake) {}

	public record Unbaked(String dial) implements SpecialModelRenderer.Unbaked<Arg> {
		public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
				Codec.STRING.fieldOf("dial").forGetter(Unbaked::dial)).apply(i, Unbaked::new));

		@Override
		public SpecialModelRenderer<Arg> bake(SpecialModelRenderer.BakingContext ctx) {
			DialType t = DialType.byId(dial);
			return new DialSpecialRenderer(t == null ? DialType.IMPACT : t);
		}

		@Override
		public MapCodec<Unbaked> type() {
			return MAP_CODEC;
		}
	}

	private final DialType type;

	public DialSpecialRenderer(DialType type) {
		this.type = type;
	}

	@Override
	public Arg extractArgument(ItemStack stack) {
		return argument(stack);
	}

	/** Lueur et tremblement d'un Dial à cet instant (aussi utilisé pour le Dial dessiné dans la main, DialHeldLayer). */
	public static Arg argument(ItemStack stack) {
		DialType t = Dials.type(stack);
		if (t == null) {
			return new Arg(0.0F, 0.0F);
		}
		Minecraft mc = Minecraft.getInstance();
		long now = mc.level != null ? mc.level.getGameTime() : 0L;
		float time = Util.getMillis() / 50.0F;
		DialData d = Dials.data(stack);
		float fill = Dials.fill(stack);
		float glow;
		float shake = 0.0F;
		switch (Dials.state(stack, now)) {
			case EMPTY -> glow = 0.0F;
			case CHARGING -> glow = 0.18F + 0.45F * fill + (d.actionAt(now) == DialData.ACT_ABSORB ? 0.12F * Mth.sin(time * 0.6F) : 0.0F);
			case CHARGED -> glow = 0.72F + 0.22F * Mth.sin(time * 0.22F);
			default -> glow = t == DialType.LAMP ? (d.mode() == 2 ? 1.0F : 0.72F) : 1.0F;
		}
		if (t == DialType.LAMP) {
			// allumée : l'ouverture brille franchement (fort / doux) ; éteinte : à peine une lueur
			glow = d.mode() == 0 || d.energy() <= 0.0F ? Math.min(glow, 0.12F * fill) : d.mode() == 2 ? 1.0F : 0.8F;
		}
		if ((t == DialType.IMPACT || t == DialType.REJECT) && fill > 0.5F) {
			shake = (t == DialType.REJECT ? 0.32F : 0.14F) * (fill - 0.5F) * 2.0F;
			if (d.actionAt(now) == DialData.ACT_RELEASE) {
				shake *= 2.5F;
			}
		}
		return new Arg(Mth.clamp(glow, 0.0F, 1.0F), shake);
	}

	@Override
	public void submit(Arg arg, PoseStack ps, SubmitNodeCollector col, int light, int overlay, boolean foil, int outline) {
		submitDial(type, arg, ps, col, light, overlay);
	}

	/** Dessine un Dial (modèle en px, centre à 0,5) dans le repère courant. */
	public static void submitDial(DialType type, Arg arg, PoseStack ps, SubmitNodeCollector col, int light, int overlay) {
		DialMeshes.Mesh mesh = DialMeshes.get(type);
		if (mesh.quads.length == 0) {
			return;
		}
		ps.pushPose();
		if (arg != null && arg.shake() > 0.0F) {
			float t = Util.getMillis() / 16.0F;
			float s = arg.shake() / 16.0F;
			ps.translate(Mth.sin(t * 1.7F) * s, Mth.sin(t * 2.3F + 1.0F) * s, Mth.sin(t * 1.3F + 2.0F) * s);
		}
		col.submitCustomGeometry(ps, RenderTypes.entityCutout(mesh.texture), (pose, vc) -> mesh.emit(vc, pose, -1, light, overlay));
		float g = arg == null ? 0.0F : arg.glow();
		if (g > 0.01F) {
			int a = Math.round(g * 255.0F);
			col.submitCustomGeometry(ps, RenderTypes.entityTranslucentEmissive(mesh.glow), (pose, vc) ->
					mesh.emit(vc, pose, a << 24 | 0xFFFFFF, 0xF000F0, overlay));
		}
		ps.popPose();
	}

	@Override
	public void getExtents(Consumer<Vector3fc> out) {
		DialMeshes.Mesh m = DialMeshes.get(type);
		float s = 1.0F / 16.0F;
		for (int i = 0; i < 8; i++) {
			out.accept(new Vector3f((i & 1) == 0 ? m.min.x : m.max.x, (i & 2) == 0 ? m.min.y : m.max.y, (i & 4) == 0 ? m.min.z : m.max.z).mul(s));
		}
	}
}
