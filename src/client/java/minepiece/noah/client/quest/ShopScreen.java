package minepiece.noah.client.quest;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.client.UiUtil;
import minepiece.noah.dial.DialItem;
import minepiece.noah.quest.QuestNet;
import minepiece.noah.quest.Shop;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;

/**
 * Boutique d'un PNJ marchand (Tetsu le forgeron, Pagaya l'artisan de Dials) : même cadre que les dialogues (portrait
 * 3D, nom, réplique qui s'écrit), et au-dessus la fiche de l'article : icône, nom, dégâts / vitesse / solidité lus sur
 * l'objet lui-même (pour un Dial : comment le charger et le déclencher), prix et bourse du joueur. Plusieurs articles :
 * une rangée d'icônes au-dessus de la fiche (clic ou flèches gauche / droite pour choisir).
 * Entrée ou « Acheter » : achat (le serveur revérifie et débite, voir Shop) ; Échap ou « Partir » : ferme.
 * Bourse trop légère : le marchand le dit tout de suite et rien n'est envoyé.
 */
public class ShopScreen extends Screen {
	private static final int BOX_H = 74;
	private static final int GOLD = UiUtil.GOLD;
	private static final int GREEN = 0xFF9FD07A;
	private static final int RED = 0xFFE06A5A;
	private static final float SPEED = 55.0F;

	private final int entityId;
	private final String npc;
	private final List<Shop.Offer> offers;
	private final List<ItemStack> stacks = new ArrayList<>();
	private int selected;
	private Shop.Offer offer;
	private ItemStack stack;
	private long balance;
	private String line;
	private long lineStart = System.currentTimeMillis();
	private boolean skipTyping;
	/** Achat confirmé par le serveur (affiche « dans ton inventaire »). */
	private boolean bought;
	/** Achat envoyé, réponse du serveur attendue. */
	private boolean pending;
	private final List<int[]> buttons = new ArrayList<>();

	public ShopScreen(QuestNet.ShopOpen open) {
		super(Component.literal("Shop"));
		this.entityId = open.entityId();
		this.npc = open.shop();
		List<Shop.Offer> list = Shop.offers(this.npc);
		this.offers = list.isEmpty() ? Shop.FORGERON : list;
		for (Shop.Offer o : this.offers) {
			this.stacks.add(o.stack().get());
		}
		select(0);
		this.balance = open.balance();
		say(StoryText.tr(key("greet"), StoryText.player() == null ? "" : StoryText.player().getName().getString()));
	}

	/** Réplique propre au marchand (story.minepiece.shop.<pnj>.<clé>) ou celle de Tetsu par défaut. */
	private String key(String k) {
		String own = "story.minepiece.shop." + this.npc + "." + k;
		return StoryText.has(own) ? own : "story.minepiece.shop." + k;
	}

	private void select(int i) {
		int n = this.offers.size();
		this.selected = ((i % n) + n) % n;
		this.offer = this.offers.get(this.selected);
		this.stack = this.stacks.get(this.selected);
		this.bought = false;
	}

	/** Lecture seule (tests) : article sélectionné. */
	public String selectedOffer() {
		return this.offer.id();
	}

	/** Tests : choisit un article par son identifiant. */
	public void selectOffer(String id) {
		for (int i = 0; i < this.offers.size(); i++) {
			if (this.offers.get(i).id().equals(id)) {
				select(i);
			}
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Lecture seule (tests) : bourse connue de l'écran, achat confirmé. */
	public long balance() {
		return this.balance;
	}

	public boolean bought() {
		return this.bought;
	}

	/** Réponse du serveur à un achat. */
	public void result(QuestNet.ShopResult r) {
		this.pending = false;
		this.balance = r.balance();
		if (r.ok()) {
			this.bought = true;
			say(StoryText.tr(key("thanks"), StoryText.player() == null ? "" : StoryText.player().getName().getString()));
		} else {
			say(StoryText.tr(key("poor"), UiUtil.formatBerries(Math.max(0, this.offer.price() - this.balance))));
		}
	}

	private void say(String text) {
		this.line = text;
		this.lineStart = System.currentTimeMillis();
		this.skipTyping = false;
	}

	private boolean typing() {
		return !this.skipTyping && visibleChars() < this.line.length();
	}

	private int visibleChars() {
		return (int) ((System.currentTimeMillis() - this.lineStart) / 1000.0F * SPEED);
	}

	private boolean affordable() {
		return this.balance >= this.offer.price();
	}

	private void buy() {
		if (this.pending) {
			return;
		}
		if (!affordable()) {
			say(StoryText.tr(key("poor"), UiUtil.formatBerries(this.offer.price() - this.balance)));
			return;
		}
		this.pending = true;
		ClientPlayNetworking.send(new QuestNet.Buy(this.entityId, this.offer.id()));
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
			buy();
			return true;
		}
		if (key == InputConstants.KEY_SPACE) {
			this.skipTyping = true;
			return true;
		}
		if (this.offers.size() > 1 && (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT)) {
			select(this.selected + (key == InputConstants.KEY_LEFT ? -1 : 1));
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			int mx = (int) event.x(), my = (int) event.y();
			for (int[] b : this.buttons) {
				if (UiUtil.inside(mx, my, b[0], b[1], b[2], b[3])) {
					if (b[4] >= 10) {
						select(b[4] - 10);
					} else if (b[4] == 1) {
						buy();
					} else {
						this.onClose();
					}
					return true;
				}
			}
			this.skipTyping = true;
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		g.fillGradient(0, this.height / 3, this.width, this.height, 0x00000000, 0xB8000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		this.buttons.clear();
		int boxW = Math.min(this.width - 20, 420);
		int bx = (this.width - boxW) / 2;
		int by = this.height - BOX_H - 10;

		// ---- portrait 3D de Tetsu (buste encadré, posé sur la boîte)
		Entity e = this.minecraft.level == null ? null : this.minecraft.level.getEntity(this.entityId);
		int pw = 62, ph = 68, px = bx + 6, py = by - ph + 3;
		boolean portrait = e instanceof LivingEntity;
		if (e instanceof LivingEntity living) {
			DialogueScreen.frame(g, px, py, pw, ph);
			float h = Math.max(0.6F, living.getBbHeight());
			int scale = (int) ((ph - 8) / (h * 0.62F));
			int cx = px + pw / 2, cy = py + ph / 2;
			InventoryScreen.extractEntityInInventoryFollowsMouse(g, px + 3, py + 3, px + pw - 3, py + ph - 3, scale,
					h * 0.28F / living.getScale(), cx + 34.0F, cy + 6.0F, living);
		}

		// ---- la réplique de Tetsu
		DialogueScreen.frame(g, bx, by, boxW, BOX_H);
		String name = StoryText.npc(this.npc);
		int nw = this.font.width(name) + 16;
		int nx = portrait ? px + pw + 6 : bx + 10;
		DialogueScreen.frame(g, nx, by - 13, nw, 15);
		UiUtil.centered(g, this.font, name, nx + nw / 2, by - 9, GOLD, true);
		String shown = typing() ? this.line.substring(0, Math.min(this.line.length(), visibleChars())) : this.line;
		List<FormattedCharSequence> wrapped = this.font.split(Component.literal(shown), boxW - 24);
		for (int i = 0; i < wrapped.size() && i < 3; i++) {
			g.text(this.font, wrapped.get(i), bx + 12, by + 10 + i * 11, UiUtil.TEXT, true);
		}

		// ---- boutons : Acheter (prix) / Partir
		String yes = StoryText.tr("story.minepiece.shop.buy", UiUtil.formatBerries(this.offer.price()));
		String no = StoryText.tr("story.minepiece.shop.leave");
		int yw = Math.max(90, this.font.width(yes) + 14), now = Math.max(70, this.font.width(no) + 14), bh = 16;
		int bxNo = bx + boxW - now - 8, bxYes = bxNo - yw - 6, yy = by + BOX_H - 21;
		button(g, bxYes, yy, yw, bh, yes, affordable() && !this.pending ? 1 : 2, mx, my);
		button(g, bxNo, yy, now, bh, no, 0, mx, my);
		this.buttons.add(new int[] {bxYes, yy, yw, bh, 1});
		this.buttons.add(new int[] {bxNo, yy, now, bh, 0});
		// bourse du joueur, en bas à gauche du cadre
		String purse = StoryText.tr("story.minepiece.shop.balance", UiUtil.formatBerries(this.balance));
		UiUtil.fit(g, this.font, purse, bx + 10, by + BOX_H - 16, bxYes - bx - 16, affordable() ? GREEN : RED, false);

		// ---- fiche de l'article, au-dessus de la boîte, à droite du portrait
		drawCard(g, portrait ? px + pw + 8 : bx + 10, bx + boxW, by);
	}

	private void drawCard(GuiGraphicsExtractor g, int left, int right, int by) {
		int cw = Math.min(236, right - left);
		int cx = right - cw;
		int ch = 92;
		int cy = by - ch - 20;
		DialogueScreen.frame(g, cx, cy, cw, ch);
		UiUtil.text(g, this.font, StoryText.tr("story.minepiece.shop.for_sale"), cx + 8, cy + 6, UiUtil.TEXT_DIM, false);
		if (this.bought) {
			String ok = StoryText.tr("story.minepiece.shop.bought");
			UiUtil.text(g, this.font, ok, cx + cw - 8 - this.font.width(ok), cy + 6, GREEN, false);
		}
		// icône agrandie dans sa case
		int sx = cx + 8, sy = cy + 18;
		g.fill(sx, sy, sx + 36, sy + 36, 0xFF000000);
		g.fill(sx + 1, sy + 1, sx + 35, sy + 35, 0xFF2A2F3A);
		g.fill(sx + 2, sy + 2, sx + 34, sy + 34, 0xFF1A1F28);
		g.pose().pushMatrix();
		g.pose().translate(sx + 2, sy + 2);
		g.pose().scale(2.0F, 2.0F);
		g.item(this.stack, 0, 0);
		g.pose().popMatrix();
		// nom et inscription
		int tx = sx + 44, tw = cx + cw - 8 - tx;
		UiUtil.fit(g, this.font, this.stack.getHoverName().getString(), tx, sy + 1, tw, GOLD, true);
		ItemLore lore = this.stack.get(DataComponents.LORE);
		if (lore != null && !lore.lines().isEmpty()) {
			UiUtil.fit(g, this.font, lore.lines().getFirst().getString(), tx, sy + 13, tw, 0xFFAEB4C0, false);
		}
		// caractéristiques lues sur l'objet (un Dial : comment le charger, comment le déclencher)
		int ry = sy + 26;
		if (this.stack.getItem() instanceof DialItem dial) {
			UiUtil.fit(g, this.font, StoryText.tr("dial.minepiece.absorb." + dial.type.source.name().toLowerCase(java.util.Locale.ROOT)),
					tx, ry, tw, UiUtil.TEXT_DIM, false);
			UiUtil.fit(g, this.font, StoryText.tr("dial.minepiece.release." + dial.type.id), tx, ry + 11, tw, UiUtil.TEXT, false);
		} else if (this.stack.getMaxDamage() > 0) {
			stat(g, tx, ry, "story.minepiece.shop.damage", number(attackDamage()));
			stat(g, tx + tw / 2, ry, "story.minepiece.shop.speed", number(attackSpeed()));
			stat(g, tx, ry + 11, "story.minepiece.shop.durability", Integer.toString(this.stack.getMaxDamage()));
		}
		// prix
		String price = StoryText.tr("story.minepiece.shop.price", UiUtil.formatBerries(this.offer.price()));
		UiUtil.fit(g, this.font, price, cx + 8, cy + ch - 15, cw - 16, GOLD, true);
		if (this.offers.size() > 1) {
			drawSelector(g, cx, cw, cy);
		}
	}

	/** Rangée d'icônes des articles, au-dessus de la fiche : l'article choisi est encadré d'or. */
	private void drawSelector(GuiGraphicsExtractor g, int cx, int cw, int cy) {
		int n = this.offers.size(), step = 19;
		int total = n * step - 1;
		int x0 = cx + cw - total, y0 = cy - 22;
		for (int i = 0; i < n; i++) {
			int x = x0 + i * step;
			boolean sel = i == this.selected;
			g.fill(x, y0, x + 18, y0 + 18, sel ? 0xFFC8962C : 0xFF000000);
			g.fill(x + 1, y0 + 1, x + 17, y0 + 17, sel ? 0xFF3A3020 : 0xFF1A1F28);
			g.item(this.stacks.get(i), x + 1, y0 + 1);
			this.buttons.add(new int[] {x, y0, 18, 18, 10 + i});
		}
	}

	private void stat(GuiGraphicsExtractor g, int x, int y, String key, String value) {
		String label = StoryText.tr(key) + " ";
		UiUtil.text(g, this.font, label, x, y, UiUtil.TEXT_DIM, false);
		UiUtil.text(g, this.font, value, x + this.font.width(label), y, UiUtil.TEXT, false);
	}

	/** Dégâts affichés comme l'info-bulle de Minecraft : 1 (poing) + les bonus de l'arme. */
	private double attackDamage() {
		return 1.0 + sum(true);
	}

	/** Coups par seconde : 4 + le malus de l'arme. */
	private double attackSpeed() {
		return 4.0 + sum(false);
	}

	private double sum(boolean damage) {
		ItemAttributeModifiers mods = this.stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
		double total = 0.0;
		for (ItemAttributeModifiers.Entry entry : mods.modifiers()) {
			if (entry.attribute().equals(damage ? Attributes.ATTACK_DAMAGE : Attributes.ATTACK_SPEED)) {
				total += entry.modifier().amount();
			}
		}
		return total;
	}

	/** 6 -> « 6 », 1.6 -> « 1,6 » en français, « 1.6 » sinon. */
	private String number(double v) {
		double r = Math.round(v * 10.0) / 10.0;
		String s = r == Math.floor(r) ? Long.toString((long) r) : Double.toString(r);
		return StoryText.tr("story.minepiece.shop.decimal").equals(",") ? s.replace('.', ',') : s;
	}

	/** style : 1 principal (or), 0 secondaire, 2 grisé (bourse trop légère). */
	private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int style, int mx, int my) {
		boolean hover = UiUtil.inside(mx, my, x, y, w, h);
		int fill = switch (style) {
			case 1 -> hover ? 0xFFC8962C : 0xFFA47A22;
			case 2 -> 0xFF3A3A3A;
			default -> hover ? 0xFF3A4A60 : 0xFF263244;
		};
		g.fill(x, y, x + w, y + h, 0xFF000000);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
		g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x40FFFFFF);
		UiUtil.centered(g, this.font, label, x + w / 2, y + 4, style == 1 ? 0xFF1A1006 : style == 2 ? 0xFF8A8A8A : UiUtil.TEXT, false);
	}
}
