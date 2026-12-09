package minepiece.noah.client.dial;

import java.util.List;
import minepiece.noah.dial.DialComponents;
import minepiece.noah.dial.DialNet;
import minepiece.noah.dial.DialRecords;
import minepiece.noah.dial.DialSource;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * Album du Vision Dial (Maj + utiliser) : les vues gardées dans la coquille, une à la fois. Image locale si elle existe
 * sur cet ordinateur, sinon une fiche (lieu, coordonnées, jour, heure, auteur). Boutons : précédente, suivante,
 * effacer (le serveur vérifie), fermer.
 */
public class VisionAlbumScreen extends Screen {
	private final int source;
	private int index;
	private Button prev, next, delete;

	public VisionAlbumScreen(int source) {
		super(Component.translatable("gui.minepiece.dial.album"));
		this.source = source;
	}

	private List<DialRecords.Shot> shots() {
		if (this.minecraft == null || this.minecraft.player == null) {
			return List.of();
		}
		ItemStack s = DialSource.byId(source).stack(this.minecraft.player);
		return s.getOrDefault(DialComponents.VISION, DialRecords.Vision.EMPTY).shots();
	}

	@Override
	protected void init() {
		int cx = this.width / 2, y = this.height / 2 + 92;
		prev = addRenderableWidget(Button.builder(Component.literal("<"), b -> index--).bounds(cx - 150, y, 30, 20).build());
		next = addRenderableWidget(Button.builder(Component.literal(">"), b -> index++).bounds(cx + 120, y, 30, 20).build());
		delete = addRenderableWidget(Button.builder(Component.translatable("gui.minepiece.dial.album.delete"), b -> {
			List<DialRecords.Shot> l = shots();
			if (index >= 0 && index < l.size()) {
				VisionCapture.forget(l.get(index).id());
				ClientPlayNetworking.send(new DialNet.AlbumDeletePayload(source, index));
			}
		}).bounds(cx - 110, y, 100, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(cx + 10, y, 100, 20).build());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		List<DialRecords.Shot> l = shots();
		index = l.isEmpty() ? 0 : Math.floorMod(index, l.size());
		prev.active = next.active = l.size() > 1;
		delete.active = !l.isEmpty();
		super.extractRenderState(g, mouseX, mouseY, partial);
		int cx = this.width / 2, cy = this.height / 2 - 10;
		g.centeredText(this.font, this.title, cx, cy - 92, 0xFFFFFFFF);
		int w = 256, h = 144;
		int x0 = cx - w / 2, y0 = cy - h / 2 - 4;
		g.fill(x0 - 3, y0 - 3, x0 + w + 3, y0 + h + 3, 0xFFE8F4FF);
		g.fill(x0 - 1, y0 - 1, x0 + w + 1, y0 + h + 1, 0xFF22303C);
		if (l.isEmpty()) {
			g.centeredText(this.font, Component.translatable("gui.minepiece.dial.album.empty"), cx, cy - 4, 0xFFBFD4E6);
			return;
		}
		DialRecords.Shot s = l.get(index);
		Identifier tex = VisionCapture.texture(s.id());
		if (tex != null) {
			int[] size = VisionCapture.size(s.id());
			int iw = w, ih = h;
			if (size != null && size[0] > 0) {
				ih = Math.min(h, Math.round((float) w * size[1] / size[0]));
			}
			g.blit(RenderPipelines.GUI_TEXTURED, tex, x0, y0 + (h - ih) / 2, 0, 0, iw, ih, iw, ih);
		} else {
			g.centeredText(this.font, Component.translatable("gui.minepiece.dial.album.no_image"), cx, cy - 30, 0xFF8FA9C4);
			g.centeredText(this.font, Component.literal(s.x() + " / " + s.y() + " / " + s.z()), cx, cy - 12, 0xFFFFFFFF);
		}
		Identifier bid = Identifier.tryParse(s.biome());
		Component biome = bid == null ? Component.literal(s.biome())
				: Component.translatableWithFallback("biome." + bid.getNamespace() + "." + bid.getPath(), s.biome());
		String place = Component.translatable("gui.minepiece.dial.album.place", biome, s.x(), s.y(), s.z()).getString();
		g.centeredText(this.font, Component.literal(place), cx, y0 + h + 8, 0xFFE6F2FF);
		String hour = String.format(java.util.Locale.ROOT, "%02d:%02d", (s.time() / 1000 + 6) % 24, (s.time() % 1000) * 60 / 1000);
		g.centeredText(this.font, Component.translatable("gui.minepiece.dial.album.when", s.day(), hour, s.author(), index + 1, l.size()), cx,
				y0 + h + 20, 0xFF9FB6CC);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
