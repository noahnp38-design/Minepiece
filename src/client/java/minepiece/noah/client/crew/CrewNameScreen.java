package minepiece.noah.client.crew;

import minepiece.noah.client.ProfileScreen;
import minepiece.noah.crew.CrewLogo;
import minepiece.noah.crew.CrewManager;
import minepiece.noah.data.Faction;
import minepiece.noah.network.CrewActionPayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * Création / renommage d'un équipage : on demande seulement le NOM (widgets vanilla : champ de texte, boutons, Entrée).
 * Le logo est choisi automatiquement selon la faction (remplace l'ancien éditeur de bannière).
 */
public class CrewNameScreen extends Screen {
	private final boolean create;
	private final String initial;
	private final Faction faction;
	private EditBox nameBox;

	public CrewNameScreen(boolean create, String initial, Faction faction) {
		super(Component.literal(create ? "Créer un équipage" : "Renommer l'équipage"));
		this.create = create;
		this.initial = initial == null ? "" : initial;
		this.faction = faction == null ? Faction.PIRATE : faction;
	}

	@Override
	protected void init() {
		int cx = this.width / 2;
		int cy = this.height / 2;
		this.nameBox = new EditBox(this.font, cx - 100, cy - 10, 200, 20, Component.literal("Nom de l'équipage"));
		this.nameBox.setMaxLength(CrewManager.NAME_MAX);
		this.nameBox.setValue(this.initial);
		this.nameBox.setHint(Component.literal("Nom de l'équipage"));
		addRenderableWidget(this.nameBox);
		addRenderableWidget(Button.builder(Component.literal(this.create ? "Créer" : "Renommer"), b -> confirm())
				.bounds(cx - 100, cy + 18, 96, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Annuler"), b -> onClose())
				.bounds(cx + 4, cy + 18, 96, 20).build());
		setInitialFocus(this.nameBox);
	}

	private void confirm() {
		String name = this.nameBox.getValue().trim();
		if (name.isEmpty()) {
			return;
		}
		ClientCrew.send(new CrewActionPayload(this.create ? CrewActionPayload.CREATE : CrewActionPayload.EDIT, name,
				CrewLogo.preset(this.faction, 0)));
		onClose();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
			confirm();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		g.text(this.font, this.title.getString(), this.width / 2 - this.font.width(this.title.getString()) / 2, this.height / 2 - 30,
				0xFFFFFFFF, true);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(new ProfileScreen(true));
	}
}
