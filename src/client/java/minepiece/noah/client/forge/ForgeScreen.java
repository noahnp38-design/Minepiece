package minepiece.noah.client.forge;

import minepiece.noah.MinePiece;
import minepiece.noah.forge.ForgeMenu;
import minepiece.noah.forge.SwordForge;
import minepiece.noah.network.ForgeNamePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

/**
 * Fenêtre de la forge à sabre : champ du nom en haut, manche / garde / lame sur un katana gravé, sabre forgé en dessous
 * (fond : tools/MakeForgeGui.java). Le nom est envoyé au serveur à chaque frappe ; c'est le serveur qui fabrique le sabre.
 */
public class ForgeScreen extends AbstractContainerScreen<ForgeMenu> {
	private static final Identifier TEXTURE = MinePiece.id("textures/gui/container/forge_de_sabre.png");
	private static final Component[] LABELS = {
			Component.translatable("gui.minepiece.forge.manche"),
			Component.translatable("gui.minepiece.forge.garde"),
			Component.translatable("gui.minepiece.forge.lame")};

	private EditBox name;

	public ForgeScreen(ForgeMenu menu, Inventory inv, Component title) {
		super(menu, inv, title, 176, 198);
		inventoryLabelY = ForgeMenu.INV_Y - 11;
	}

	@Override
	protected void init() {
		super.init();
		name = new EditBox(font, leftPos + 41, topPos + 21, 96, 12, Component.translatable("gui.minepiece.forge.name"));
		name.setCanLoseFocus(false);
		name.setTextColor(0xFFFFFFFF);
		name.setBordered(false);
		name.setMaxLength(SwordForge.MAX_NAME);
		name.setHint(Component.translatable("gui.minepiece.forge.name").withStyle(ChatFormatting.DARK_GRAY));
		name.setValue(menu.getName());
		name.setResponder(this::onNameChanged);
		addRenderableWidget(name);
		setInitialFocus(name);
	}

	private void onNameChanged(String value) {
		menu.setName(value);
		ClientPlayNetworking.send(new ForgeNamePayload(value));
	}

	@Override
	public void resize(int width, int height) {
		String value = name.getValue();
		init(width, height);
		name.setValue(value);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isEscape()) {
			minecraft.player.closeContainer();
			return true;
		}
		// tant que le champ a le focus, les touches servent au nom (pas de fermeture avec E)
		if (name.keyPressed(event) || name.canConsumeInput()) {
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractBackground(g, mouseX, mouseY, partialTick);
		g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		super.extractLabels(g, mouseX, mouseY);
		for (int i = 0; i < 3; i++) {
			int[] p = ForgeMenu.SLOT_POS[i];
			int w = font.width(LABELS[i]);
			g.text(font, LABELS[i], p[0] + 8 - w / 2, p[1] + 22, 0xFF404040, false);
		}
	}
}
